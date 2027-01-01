/*
 * tinyasr_jni.c - JNI bridge for cl.streambox.tv.voice.TinyAsrNative.
 *
 * Own code (not derived from ampl0/tinyasr, which is GPL). Links against the
 * Apache-2.0 TinyASR C API of dkaraush/tinyasr, pinned in
 * third_party/tinyasr/README.md (upstream commit c2e03f2).
 *
 * Java API (all static native, class cl.streambox.tv.voice.TinyAsrNative):
 *   static native String  version();
 *   static native long    load(String asrPath, String vadPath, int threads);
 *   static native String  lastError();
 *   static native String  languages(long handle);
 *   static native String  transcribe(long handle, float[] pcm, String language, int beam);
 *   static native String  transcribeWithContext(long handle, float[] pcm, String language,
 *                                               int beam, String context);
 *   static native void    free(long handle);
 *
 * Audio is expected as 16 kHz mono float in [-1, 1] (the Java side already
 * resamples). The whole recording is transcribed with the file / full-context
 * second-pass API (tinyasr_file_*) and returned as plain text: words joined by
 * single spaces, except words whose "join" flag is set. No tinypar model is
 * loaded, so no paragraph/line-break insertion is done.
 *
 * Context biasing (transcribeWithContext):
 *   `context` is raw text with channel names separated by comma, semicolon,
 *   pipe, tab, newline, or a period followed by whitespace/end. It is passed
 *   to tinyasr_file_set_context() as the `title` source (weight 2.0 in
 *   TinyASR), with score 0 (upstream default 1.3). Names are normalized into
 *   " | "-separated phrases first, because TinyASR turns adjacent title words
 *   into 2-word context phrases even across commas; otherwise "TVN, TVN3"
 *   would also bias "TVN TVN3". A null/empty/whitespace-only context behaves
 *   exactly like transcribe(). Context longer than 8192 bytes is truncated at
 *   a name boundary and logged. TinyASR keeps at most 32 context phrases;
 *   passing more names is allowed but the extra ones are ranked out by
 *   TinyASR itself. Measure and rationale for field/score: see
 *   third_party/tinyasr/README.md ("Contexto de canales").
 *
 * Threads:
 *   load(..., threads): threads <= 0 picks the count of big cores (sysfs
 *   cpu_capacity >= 90% of the max; fallback: online CPUs capped at 4).
 *   Explicit values are honored, clamped to 1..8. The thread that calls
 *   transcribe() is pinned to the big cores (sched_setaffinity) before the
 *   first pass, so TinyASR's worker threads inherit that affinity. Pinning is
 *   best-effort: if sysfs or sched_setaffinity fail, transcription still runs.
 *
 * Error handling:
 *   lastError() returns the last error from load/languages/transcribe/free
 *   as a readable message (empty string when the last call succeeded). It is
 *   a process-wide message guarded by a lock, so it can be read from a
 *   different thread than the one that made the failing call. logcat tag:
 *   TinyAsrJni. Returned strings are UTF-8 -> UTF-16 converted (works for any
 *   model language, not only Spanish).
 */

#define _GNU_SOURCE

#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdarg.h>

#ifdef __ANDROID__
#include <android/log.h>
#include <sched.h>
#include <unistd.h>
#include <pthread.h>
#define TINYASR_LOG_TAG "TinyAsrJni"
#define TINYASR_LOGI(...) __android_log_print(ANDROID_LOG_INFO, TINYASR_LOG_TAG, __VA_ARGS__)
#define TINYASR_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TINYASR_LOG_TAG, __VA_ARGS__)
#elif defined(_WIN32)
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#define TINYASR_LOGI(...) do { fprintf(stderr, "I/TinyAsrJni: " __VA_ARGS__); fputc('\n', stderr); } while (0)
#define TINYASR_LOGE(...) do { fprintf(stderr, "E/TinyAsrJni: " __VA_ARGS__); fputc('\n', stderr); } while (0)
#else
#include <pthread.h>
#include <sched.h>
#include <unistd.h>
#define TINYASR_LOGI(...) do { fprintf(stderr, "I/TinyAsrJni: " __VA_ARGS__); fputc('\n', stderr); } while (0)
#define TINYASR_LOGE(...) do { fprintf(stderr, "E/TinyAsrJni: " __VA_ARGS__); fputc('\n', stderr); } while (0)
#endif

#include "tinyasr.h"

/* ------------------------------------------------------------------------- */
/* Small synchronization layer (Android/Linux: pthread; host tests: Windows) */
/* ------------------------------------------------------------------------- */

#ifdef _WIN32
typedef SRWLOCK tinyasr_lock_t;
#define TINYASR_LOCK_STATIC_INIT SRWLOCK_INIT
static void lock_init(tinyasr_lock_t *l) { InitializeSRWLock(l); }
static void lock_destroy(tinyasr_lock_t *l) { (void)l; }
static void lock_lock(tinyasr_lock_t *l) { AcquireSRWLockExclusive(l); }
static void lock_unlock(tinyasr_lock_t *l) { ReleaseSRWLockExclusive(l); }
#else
typedef pthread_mutex_t tinyasr_lock_t;
#define TINYASR_LOCK_STATIC_INIT PTHREAD_MUTEX_INITIALIZER
static void lock_init(tinyasr_lock_t *l) { pthread_mutex_init(l, NULL); }
static void lock_destroy(tinyasr_lock_t *l) { pthread_mutex_destroy(l); }
static void lock_lock(tinyasr_lock_t *l) { pthread_mutex_lock(l); }
static void lock_unlock(tinyasr_lock_t *l) { pthread_mutex_unlock(l); }
#endif

/* ------------------------------------------------------------------------- */
/* Last error (process-wide, readable from any thread)                       */
/* ------------------------------------------------------------------------- */

#define TINYASR_ERR_MAX 640
static tinyasr_lock_t g_err_lock = TINYASR_LOCK_STATIC_INIT;
static char g_last_error[TINYASR_ERR_MAX];

static void clear_error(void)
{
    lock_lock(&g_err_lock);
    g_last_error[0] = '\0';
    lock_unlock(&g_err_lock);
}

static void set_error(const char *fmt, ...)
{
    va_list ap;
    char msg[TINYASR_ERR_MAX];

    va_start(ap, fmt);
    vsnprintf(msg, sizeof(msg), fmt, ap);
    va_end(ap);

    lock_lock(&g_err_lock);
    snprintf(g_last_error, sizeof(g_last_error), "%s", msg);
    lock_unlock(&g_err_lock);
    TINYASR_LOGE("%s", msg);
}

/* ------------------------------------------------------------------------- */
/* UTF-8 <-> UTF-16 helpers (standard UTF-8, not JNI modified UTF-8)         */
/* ------------------------------------------------------------------------- */

/* Standard UTF-8 -> Java String. Model output is valid UTF-8; malformed
 * bytes/sequences are replaced by U+FFFD instead of throwing. */
static jstring new_string_utf8(JNIEnv *env, const char *s)
{
    const unsigned char *p;
    size_t len, out_cap, out = 0;
    jchar *buf;
    jstring result;

    if (s == NULL) {
        s = "";
    }
    len = strlen(s);
    /* At most one UTF-16 unit per input byte (ASCII), or two per 4-byte
     * sequence: len is always enough, plus one spare. */
    out_cap = len + 1;
    buf = (jchar *)malloc(out_cap * sizeof(jchar));
    if (buf == NULL) {
        return NULL;
    }
    p = (const unsigned char *)s;
    while (*p != '\0') {
        uint32_t cp;
        size_t n;
        unsigned char c = *p;
        if (c < 0x80) {
            cp = c;
            n = 1;
        } else if ((c & 0xE0) == 0xC0 && p[1] != '\0') {
            cp = ((uint32_t)(c & 0x1F) << 6) | (uint32_t)(p[1] & 0x3F);
            n = 2;
            if (cp < 0x80) {
                cp = 0xFFFD;
            }
        } else if ((c & 0xF0) == 0xE0 && p[1] != '\0' && p[2] != '\0') {
            cp = ((uint32_t)(c & 0x0F) << 12) | ((uint32_t)(p[1] & 0x3F) << 6) |
                 (uint32_t)(p[2] & 0x3F);
            n = 3;
            if (cp < 0x800) {
                cp = 0xFFFD;
            }
        } else if ((c & 0xF8) == 0xF0 && p[1] != '\0' && p[2] != '\0' && p[3] != '\0') {
            cp = ((uint32_t)(c & 0x07) << 18) | ((uint32_t)(p[1] & 0x3F) << 12) |
                 ((uint32_t)(p[2] & 0x3F) << 6) | (uint32_t)(p[3] & 0x3F);
            n = 4;
            if (cp < 0x10000 || cp > 0x10FFFF) {
                cp = 0xFFFD;
            }
        } else {
            cp = 0xFFFD;
            n = 1;
        }
        p += n;

        if (cp <= 0xFFFF) {
            if (cp >= 0xD800 && cp <= 0xDFFF) {
                cp = 0xFFFD;
            }
            buf[out++] = (jchar)cp;
        } else {
            cp -= 0x10000;
            buf[out++] = (jchar)(0xD800 + (cp >> 10));
            buf[out++] = (jchar)(0xDC00 + (cp & 0x3FF));
        }
    }
    result = (*env)->NewString(env, buf, (jsize)out);
    free(buf);
    return result;
}

/* Java String -> standard UTF-8 (malloc'd, NUL-terminated). Returns NULL for
 * a null jstring or allocation failure. Embedded NULs become U+0000 in UTF-8
 * (a C string would truncate there; callers only pass paths/languages). */
static char *jstring_to_utf8(JNIEnv *env, jstring s)
{
    const jchar *u;
    jsize n, i;
    size_t cap, out = 0;
    char *buf;

    if (s == NULL) {
        return NULL;
    }
    n = (*env)->GetStringLength(env, s);
    u = (*env)->GetStringChars(env, s, NULL);
    if (u == NULL) {
        return NULL;
    }
    cap = (size_t)n * 3 + 1;
    buf = (char *)malloc(cap);
    if (buf == NULL) {
        (*env)->ReleaseStringChars(env, s, u);
        return NULL;
    }
    for (i = 0; i < n; i++) {
        uint32_t cp = u[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < n) {
            uint32_t lo = u[i + 1];
            if (lo >= 0xDC00 && lo <= 0xDFFF) {
                cp = 0x10000 + ((cp - 0xD800) << 10) + (lo - 0xDC00);
                i++;
            } else {
                cp = 0xFFFD;
            }
        } else if (cp >= 0xD800 && cp <= 0xDFFF) {
            cp = 0xFFFD;
        }

        if (cp <= 0x7F) {
            buf[out++] = (char)cp;
        } else if (cp <= 0x7FF) {
            buf[out++] = (char)(0xC0 | (cp >> 6));
            buf[out++] = (char)(0x80 | (cp & 0x3F));
        } else if (cp <= 0xFFFF) {
            buf[out++] = (char)(0xE0 | (cp >> 12));
            buf[out++] = (char)(0x80 | ((cp >> 6) & 0x3F));
            buf[out++] = (char)(0x80 | (cp & 0x3F));
        } else {
            buf[out++] = (char)(0xF0 | (cp >> 18));
            buf[out++] = (char)(0x80 | ((cp >> 12) & 0x3F));
            buf[out++] = (char)(0x80 | ((cp >> 6) & 0x3F));
            buf[out++] = (char)(0x80 | (cp & 0x3F));
        }
    }
    buf[out] = '\0';
    (*env)->ReleaseStringChars(env, s, u);
    return buf;
}

/* ------------------------------------------------------------------------- */
/* Dynamic string buffer + JSON word-piece parser                            */
/* ------------------------------------------------------------------------- */

static int ensure_cap(char **buf, size_t *cap, size_t need)
{
    size_t nc;
    char *nb;

    if (need + 1 <= *cap) {
        return 0;
    }
    nc = (*cap != 0) ? *cap : 64;
    while (nc < need + 1) {
        if (nc > (SIZE_MAX / 2)) {
            return -1;
        }
        nc *= 2;
    }
    nb = (char *)realloc(*buf, nc);
    if (nb == NULL) {
        return -1;
    }
    *buf = nb;
    *cap = nc;
    return 0;
}

static int append_bytes(char **buf, size_t *len, size_t *cap, const char *data, size_t n)
{
    if (n == 0) {
        return 0;
    }
    if (ensure_cap(buf, cap, *len + n) != 0) {
        return -1;
    }
    memcpy(*buf + *len, data, n);
    *len += n;
    (*buf)[*len] = '\0';
    return 0;
}

static int append_byte(char **buf, size_t *len, size_t *cap, char c)
{
    return append_bytes(buf, len, cap, &c, 1);
}

static int append_codepoint_utf8(char **buf, size_t *len, size_t *cap, uint32_t cp)
{
    char tmp[4];
    size_t n;

    if (cp <= 0x7F) {
        tmp[0] = (char)cp;
        n = 1;
    } else if (cp <= 0x7FF) {
        tmp[0] = (char)(0xC0 | (cp >> 6));
        tmp[1] = (char)(0x80 | (cp & 0x3F));
        n = 2;
    } else if (cp <= 0xFFFF) {
        tmp[0] = (char)(0xE0 | (cp >> 12));
        tmp[1] = (char)(0x80 | ((cp >> 6) & 0x3F));
        tmp[2] = (char)(0x80 | (cp & 0x3F));
        n = 3;
    } else {
        tmp[0] = (char)(0xF0 | (cp >> 18));
        tmp[1] = (char)(0x80 | ((cp >> 12) & 0x3F));
        tmp[2] = (char)(0x80 | ((cp >> 6) & 0x3F));
        tmp[3] = (char)(0x80 | (cp & 0x3F));
        n = 4;
    }
    return append_bytes(buf, len, cap, tmp, n);
}

static int hex4(const char *p, uint32_t *out)
{
    uint32_t v = 0;
    int i;

    for (i = 0; i < 4; i++) {
        char c = p[i];
        v <<= 4;
        if (c >= '0' && c <= '9') {
            v |= (uint32_t)(c - '0');
        } else if (c >= 'a' && c <= 'f') {
            v |= (uint32_t)(c - 'a' + 10);
        } else if (c >= 'A' && c <= 'F') {
            v |= (uint32_t)(c - 'A' + 10);
        } else {
            return -1;
        }
    }
    *out = v;
    return 0;
}

/* Parse a JSON string at *pp into a newly allocated UTF-8 buffer. */
static int parse_json_string(const char **pp, char **out, size_t *out_len)
{
    const char *p = *pp;
    char *buf = NULL;
    size_t len = 0, cap = 0;

    if (*p != '"') {
        return -1;
    }
    p++;
    while (*p != '"') {
        unsigned char c = (unsigned char)*p;
        if (c == '\0') {
            free(buf);
            return -1;
        }
        if (c == '\\') {
            char e;
            p++;
            e = *p;
            if (e == '\0') {
                free(buf);
                return -1;
            }
            p++;
            switch (e) {
                case '"':  if (append_byte(&buf, &len, &cap, '"') != 0)  { free(buf); return -1; } break;
                case '\\': if (append_byte(&buf, &len, &cap, '\\') != 0) { free(buf); return -1; } break;
                case '/':  if (append_byte(&buf, &len, &cap, '/') != 0)  { free(buf); return -1; } break;
                case 'b':  if (append_byte(&buf, &len, &cap, '\b') != 0) { free(buf); return -1; } break;
                case 'f':  if (append_byte(&buf, &len, &cap, '\f') != 0) { free(buf); return -1; } break;
                case 'n':  if (append_byte(&buf, &len, &cap, '\n') != 0) { free(buf); return -1; } break;
                case 'r':  if (append_byte(&buf, &len, &cap, '\r') != 0) { free(buf); return -1; } break;
                case 't':  if (append_byte(&buf, &len, &cap, '\t') != 0) { free(buf); return -1; } break;
                case 'u': {
                    uint32_t cp, lo;
                    if (hex4(p, &cp) != 0) {
                        free(buf);
                        return -1;
                    }
                    p += 4;
                    if (cp >= 0xD800 && cp <= 0xDBFF) {
                        if (p[0] == '\\' && p[1] == 'u' && hex4(p + 2, &lo) == 0 &&
                            lo >= 0xDC00 && lo <= 0xDFFF) {
                            cp = 0x10000 + ((cp - 0xD800) << 10) + (lo - 0xDC00);
                            p += 6;
                        } else {
                            cp = 0xFFFD;
                        }
                    } else if (cp >= 0xDC00 && cp <= 0xDFFF) {
                        cp = 0xFFFD;
                    }
                    if (append_codepoint_utf8(&buf, &len, &cap, cp) != 0) {
                        free(buf);
                        return -1;
                    }
                    break;
                }
                default:
                    free(buf);
                    return -1;
            }
        } else {
            if (c < 0x20) {
                free(buf);
                return -1;
            }
            if (append_byte(&buf, &len, &cap, (char)c) != 0) {
                free(buf);
                return -1;
            }
            p++;
        }
    }
    p++;
    if (buf == NULL) {
        buf = (char *)malloc(1);
        if (buf == NULL) {
            return -1;
        }
        buf[0] = '\0';
    }
    *pp = p;
    *out = buf;
    *out_len = len;
    return 0;
}

static int skip_ws(const char **pp)
{
    const char *p = *pp;
    while (*p != '\0' && (unsigned char)*p <= ' ') {
        p++;
    }
    *pp = p;
    return 0;
}

static int skip_json_value(const char **pp)
{
    const char *p = *pp;

    skip_ws(&p);
    if (*p == '"') {
        char *tmp = NULL;
        size_t tl = 0;
        if (parse_json_string(&p, &tmp, &tl) != 0) {
            return -1;
        }
        free(tmp);
    } else if (*p == '{' || *p == '[') {
        int depth = 0;
        while (*p != '\0') {
            if (*p == '"') {
                char *tmp = NULL;
                size_t tl = 0;
                if (parse_json_string(&p, &tmp, &tl) != 0) {
                    return -1;
                }
                free(tmp);
            } else {
                if (*p == '{' || *p == '[') {
                    depth++;
                } else if (*p == '}' || *p == ']') {
                    depth--;
                    if (depth == 0) {
                        p++;
                        break;
                    }
                }
                p++;
            }
        }
        if (depth != 0) {
            return -1;
        }
    } else {
        while (*p != '\0' && *p != ',' && *p != '}' && *p != ']' &&
               (unsigned char)*p > ' ') {
            p++;
        }
    }
    *pp = p;
    return 0;
}

/*
 * Append one piece from tinyasr_file_next() to the plain-text output.
 * Input is a JSON array of words:
 *   [{"text":"Hola,","start":0.52,"end":0.90}, ...]
 * with "join":true on words written without a preceding space.
 * Returns 0 on success, -1 on malformed JSON or allocation failure.
 */
static int append_piece_json(char **out, size_t *out_len, size_t *out_cap, const char *json)
{
    const char *p = json;

    if (p == NULL) {
        return -1;
    }
    skip_ws(&p);
    if (*p != '[') {
        return -1;
    }
    p++;
    for (;;) {
        skip_ws(&p);
        if (*p == ']') {
            p++;
            break;
        }
        if (*p != '{') {
            return -1;
        }
        p++;

        char *text = NULL;
        size_t tlen = 0;
        int join = 0;

        for (;;) {
            char *key = NULL;
            size_t klen = 0;

            skip_ws(&p);
            if (*p == '}') {
                p++;
                break;
            }
            if (*p != '"') {
                free(text);
                return -1;
            }
            if (parse_json_string(&p, &key, &klen) != 0) {
                free(text);
                return -1;
            }
            skip_ws(&p);
            if (*p != ':') {
                free(key);
                free(text);
                return -1;
            }
            p++;
            skip_ws(&p);

            if (klen == 4 && memcmp(key, "text", 4) == 0) {
                char *val = NULL;
                size_t vlen = 0;
                free(key);
                if (*p != '"' || parse_json_string(&p, &val, &vlen) != 0) {
                    free(text);
                    return -1;
                }
                free(text);
                text = val;
                tlen = vlen;
            } else if (klen == 4 && memcmp(key, "join", 4) == 0) {
                free(key);
                if (strncmp(p, "true", 4) == 0) {
                    join = 1;
                    p += 4;
                } else if (strncmp(p, "false", 5) == 0) {
                    join = 0;
                    p += 5;
                } else {
                    free(text);
                    return -1;
                }
            } else {
                free(key);
                if (skip_json_value(&p) != 0) {
                    free(text);
                    return -1;
                }
            }

            skip_ws(&p);
            if (*p == ',') {
                p++;
                continue;
            }
            if (*p == '}') {
                p++;
                break;
            }
            free(text);
            return -1;
        }

        if (text != NULL && tlen > 0) {
            if (*out_len > 0 && !join) {
                if (append_byte(out, out_len, out_cap, ' ') != 0) {
                    free(text);
                    return -1;
                }
            }
            if (append_bytes(out, out_len, out_cap, text, tlen) != 0) {
                free(text);
                return -1;
            }
        }
        free(text);

        skip_ws(&p);
        if (*p == ',') {
            p++;
            continue;
        }
        if (*p == ']') {
            p++;
            break;
        }
        return -1;
    }
    skip_ws(&p);
    if (*p != '\0') {
        return -1;
    }
    return 0;
}

/* ------------------------------------------------------------------------- */
/* Handles registry (refcounted; free() waits for in-flight calls to drain)  */
/* ------------------------------------------------------------------------- */

typedef struct tinyasr_handle {
    tinyasr_models *models;
    tinyasr_lock_t lock; /* serializes transcriptions on this handle */
    int refs;            /* registry ownership + in-flight calls */
    int threads;
} tinyasr_handle;

static tinyasr_lock_t g_registry_lock = TINYASR_LOCK_STATIC_INIT;
static tinyasr_handle **g_handles;
static size_t g_handle_count;
static size_t g_handle_cap;

static tinyasr_handle *handle_acquire(jlong raw)
{
    tinyasr_handle *h;
    size_t i;
    int found = 0;

    if (raw == 0) {
        return NULL;
    }
    h = (tinyasr_handle *)(intptr_t)raw;
    lock_lock(&g_registry_lock);
    for (i = 0; i < g_handle_count; i++) {
        if (g_handles[i] == h) {
            h->refs++;
            found = 1;
            break;
        }
    }
    lock_unlock(&g_registry_lock);
    return found ? h : NULL;
}

static void handle_release(tinyasr_handle *h)
{
    int destroy = 0;

    lock_lock(&g_registry_lock);
    h->refs--;
    if (h->refs <= 0) {
        destroy = 1;
    }
    lock_unlock(&g_registry_lock);

    if (destroy) {
        lock_destroy(&h->lock);
        if (h->models != NULL) {
            tinyasr_free(h->models);
        }
        free(h);
    }
}

/* ------------------------------------------------------------------------- */
/* CPU affinity / thread count (Android only; no-ops elsewhere)              */
/* ------------------------------------------------------------------------- */

#ifdef __ANDROID__

/* Fill set with the cores whose cpu_capacity is >= 90% of the max. Returns
 * the number of big cores found (0: sysfs unavailable or no capacity data). */
static int read_big_cores(cpu_set_t *set)
{
    int cap[CPU_SETSIZE];
    int n = 0, max = 0, i, big = 0;

    CPU_ZERO(set);
    for (; n < CPU_SETSIZE; n++) {
        char path[96];
        FILE *f;
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        f = fopen(path, "r");
        if (f == NULL) {
            break;
        }
        if (fscanf(f, "%d", &cap[n]) != 1) {
            cap[n] = 0;
        }
        fclose(f);
        if (cap[n] > max) {
            max = cap[n];
        }
    }
    if (max <= 0) {
        return 0;
    }
    for (i = 0; i < n; i++) {
        if (cap[i] * 10 >= max * 9) {
            CPU_SET(i, set);
            big++;
        }
    }
    return big;
}

static int count_big_cores(void)
{
    cpu_set_t set;
    return read_big_cores(&set);
}

/* Pin the calling thread (and therefore TinyASR's workers, which inherit its
 * affinity) to the big cores. Returns the number of big cores, or 0 if the
 * affinity could not be set. */
static int pin_to_big_cores(void)
{
    cpu_set_t set;
    int big = read_big_cores(&set);

    if (big <= 0) {
        return 0;
    }
    if (sched_setaffinity(0, sizeof(set), &set) != 0) {
        return 0;
    }
    return big;
}

#else /* !__ANDROID__ */

static int count_big_cores(void)
{
    return 0;
}

static int pin_to_big_cores(void)
{
    return 0;
}

#endif

static int choose_threads(int requested)
{
    int big = count_big_cores();
    int n;

    if (requested > 0) {
        n = requested;
    } else if (big > 0) {
        n = big;
    } else {
#ifdef __ANDROID__
        long online = sysconf(_SC_NPROCESSORS_ONLN);
        n = (online > 0 && online < 4) ? (int)online : 4;
#else
        n = 4;
#endif
    }
    if (n < 1) {
        n = 1;
    }
    if (n > 8) {
        n = 8;
    }
    TINYASR_LOGI("tinyasr threads: requested=%d big_cores=%d -> %d", requested, big, n);
    return n;
}

/* ------------------------------------------------------------------------- */
/* JNI entry points                                                          */
/* ------------------------------------------------------------------------- */

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved)
{
    (void)vm;
    (void)reserved;
    TINYASR_LOGI("libtinyasr_jni loaded (tinyasr API/model version %u)", (unsigned)tinyasr_version());
    return JNI_VERSION_1_6;
}

JNIEXPORT jstring JNICALL Java_cl_streambox_tv_voice_TinyAsrNative_version(JNIEnv *env, jclass cls)
{
    char buf[32];
    (void)cls;

    snprintf(buf, sizeof(buf), "%u", (unsigned)tinyasr_version());
    return new_string_utf8(env, buf);
}

JNIEXPORT jstring JNICALL Java_cl_streambox_tv_voice_TinyAsrNative_lastError(JNIEnv *env, jclass cls)
{
    char buf[TINYASR_ERR_MAX];
    (void)cls;

    lock_lock(&g_err_lock);
    memcpy(buf, g_last_error, sizeof(buf));
    buf[sizeof(buf) - 1] = '\0';
    lock_unlock(&g_err_lock);
    return new_string_utf8(env, buf);
}

JNIEXPORT jlong JNICALL Java_cl_streambox_tv_voice_TinyAsrNative_load(
    JNIEnv *env, jclass cls, jstring asr_path, jstring vad_path, jint threads)
{
    char err[512];
    char *asr = NULL;
    char *vad = NULL;
    tinyasr_models *models = NULL;
    tinyasr_handle *h = NULL;
    int effective;
    (void)cls;

    clear_error();
    if (asr_path == NULL || vad_path == NULL) {
        set_error("load: missing model path");
        return 0;
    }
    asr = jstring_to_utf8(env, asr_path);
    vad = jstring_to_utf8(env, vad_path);
    if (asr == NULL || vad == NULL) {
        set_error("load: could not read model path");
        free(asr);
        free(vad);
        return 0;
    }
    if (asr[0] == '\0') {
        set_error("load: empty ASR model path");
        free(asr);
        free(vad);
        return 0;
    }
    if (vad[0] == '\0') {
        set_error("load: empty VAD model path");
        free(asr);
        free(vad);
        return 0;
    }

    err[0] = '\0';
    models = tinyasr_load_file(asr, vad, err, sizeof(err));
    free(asr);
    free(vad);
    if (models == NULL) {
        set_error("load: %s", err[0] != '\0' ? err : "could not load TinyASR models");
        return 0;
    }

    effective = choose_threads((int)threads);
    tinyasr_set_threads(models, (uint32_t)effective);

    h = (tinyasr_handle *)calloc(1, sizeof(*h));
    if (h == NULL) {
        tinyasr_free(models);
        set_error("load: out of memory");
        return 0;
    }
    h->models = models;
    h->refs = 1;
    h->threads = effective;
    lock_init(&h->lock);

    lock_lock(&g_registry_lock);
    if (g_handle_count == g_handle_cap) {
        size_t nc = (g_handle_cap != 0) ? g_handle_cap * 2 : 4;
        tinyasr_handle **nh = (tinyasr_handle **)realloc(g_handles, nc * sizeof(*nh));
        if (nh == NULL) {
            lock_unlock(&g_registry_lock);
            lock_destroy(&h->lock);
            tinyasr_free(models);
            free(h);
            set_error("load: out of memory");
            return 0;
        }
        g_handles = nh;
        g_handle_cap = nc;
    }
    g_handles[g_handle_count++] = h;
    lock_unlock(&g_registry_lock);

    TINYASR_LOGI("tinyasr model loaded (%d threads, handle %p)", effective, (void *)h);
    return (jlong)(intptr_t)h;
}

JNIEXPORT jstring JNICALL Java_cl_streambox_tv_voice_TinyAsrNative_languages(
    JNIEnv *env, jclass cls, jlong handle)
{
    tinyasr_handle *h;
    uint32_t count, i;
    char *buf = NULL;
    size_t len = 0, cap = 0;
    jstring result;
    (void)cls;

    clear_error();
    h = handle_acquire(handle);
    if (h == NULL) {
        set_error("languages: invalid handle");
        return NULL;
    }
    count = tinyasr_lang_count(h->models);
    for (i = 0; i < count; i++) {
        const char *code = tinyasr_lang(h->models, i);
        if (code == NULL || code[0] == '\0') {
            continue;
        }
        if (len > 0 && append_byte(&buf, &len, &cap, ',') != 0) {
            free(buf);
            handle_release(h);
            set_error("languages: out of memory");
            return NULL;
        }
        if (append_bytes(&buf, &len, &cap, code, strlen(code)) != 0) {
            free(buf);
            handle_release(h);
            set_error("languages: out of memory");
            return NULL;
        }
    }
    if (buf == NULL) {
        buf = (char *)malloc(1);
        if (buf == NULL) {
            handle_release(h);
            set_error("languages: out of memory");
            return NULL;
        }
        buf[0] = '\0';
    }
    result = new_string_utf8(env, buf);
    free(buf);
    handle_release(h);
    if (result == NULL) {
        set_error("languages: out of memory building result");
    }
    return result;
}

#define TINYASR_PUSH_CHUNK 160000 /* 10 s at 16 kHz: keeps the file window bounded */

/*
 * Context biasing for transcribeWithContext().
 *
 * tinyasr_file_set_context(f, title, description, caption, score) compiles
 * raw text into an Aho-Corasick bias graph over the model's BPE tokens:
 *   - `title` has source weight 2.0 (caption 1.3, description 1.0) and is the
 *     only source that keeps single-token CamelCase/acronym words, so channel
 *     names go to `title`.
 *   - TinyASR keeps at most 32 phrases and, for titles, also emits 2-word
 *     phrases from adjacent words. A comma does NOT reset that 2-word window,
 *     so "TVN, TVN3" would bias "TVN TVN3"; names are therefore joined with
 *     " | " (an invalid single-character token that resets the window).
 *   - score 0 asks for TinyASR's default (1.3 at the pinned commit). This is
 *     deliberately conservative: measured on the TTS samples, scores >= 10
 *     rescue "Pon TVN"/"Pon ESPN" in short focused lists but hallucinate
 *     channel names inside unrelated phrases. See third_party/tinyasr/README.md
 *     ("Contexto de canales") for the measurements.
 */
#define TINYASR_CONTEXT_SCORE 0.0f
#define TINYASR_CONTEXT_MAX_BYTES 8192

static int is_context_sep(const char *raw, size_t i, size_t limit)
{
    char c = raw[i];
    if (c == ',' || c == ';' || c == '|' || c == '\n' || c == '\r' || c == '\t') {
        return 1;
    }
    if (c == '.' && (i + 1 >= limit || raw[i + 1] == ' ' || raw[i + 1] == '\t' ||
                     raw[i + 1] == '\n' || raw[i + 1] == '\r')) {
        return 1;
    }
    return 0;
}

/* Normalize a channel-name list into independent " | "-separated phrases.
 * Returns a malloc'd UTF-8 string ("" when the input has no usable text), or
 * NULL on allocation failure. */
static char *build_context_text(const char *raw)
{
    char *out = NULL;
    size_t len = 0, cap = 0, i, n, limit;
    int pending_sep = 0, truncated = 0;

    if (raw == NULL) {
        return NULL;
    }
    n = strlen(raw);
    limit = n;
    if (limit > TINYASR_CONTEXT_MAX_BYTES) {
        limit = TINYASR_CONTEXT_MAX_BYTES;
        while (limit > 0 && !is_context_sep(raw, limit - 1, limit)) {
            limit--;
        }
        if (limit == 0) {
            limit = TINYASR_CONTEXT_MAX_BYTES;
            while (limit > 0 && limit < n && ((unsigned char)raw[limit] & 0xC0) == 0x80) {
                limit--;
            }
        }
        truncated = 1;
    }
    for (i = 0; i < limit; i++) {
        char c = raw[i];
        if (is_context_sep(raw, i, limit)) {
            while (len > 0 && out[len - 1] == ' ') {
                len--;
            }
            if (len > 0) {
                pending_sep = 1;
            }
            continue;
        }
        if ((c == ' ' || c == '\f' || c == '\v') && (len == 0 || pending_sep)) {
            continue;
        }
        if (pending_sep) {
            if (append_bytes(&out, &len, &cap, " | ", 3) != 0) {
                free(out);
                return NULL;
            }
            pending_sep = 0;
        }
        if (append_byte(&out, &len, &cap, c) != 0) {
            free(out);
            return NULL;
        }
    }
    while (len > 0 && out[len - 1] == ' ') {
        len--;
    }
    if (out == NULL) {
        out = (char *)malloc(1);
        if (out == NULL) {
            return NULL;
        }
    }
    out[len] = '\0';
    if (truncated) {
        TINYASR_LOGI("tinyasr context truncated to %u bytes (%u -> %u)", (unsigned)limit,
                     (unsigned)n, (unsigned)len);
    }
    return out;
}

static jstring transcribe_common(JNIEnv *env, const char *op, jlong handle, jfloatArray pcm,
                                 jstring language, jint beam, jstring context)
{
    tinyasr_handle *h;
    char *lang = NULL;
    char *ctx = NULL;
    jsize n;
    jfloat *samples = NULL;
    char err[512];
    tinyasr_file *f = NULL;
    char *text = NULL;
    size_t text_len = 0, text_cap = 0;
    int failed = 0;
    int parse_failed = 0;
    int file_started = 0;
    jstring result = NULL;

    clear_error();
    if (pcm == NULL) {
        set_error("%s: audio array is null", op);
        return NULL;
    }
    if (beam < 0) {
        set_error("%s: invalid beam %d", op, (int)beam);
        return NULL;
    }
    lang = jstring_to_utf8(env, language);
    if (language != NULL && lang == NULL) {
        set_error("%s: could not read language", op);
        return NULL;
    }
    if (lang == NULL || lang[0] == '\0') {
        free(lang);
        set_error("%s: no language given", op);
        return NULL;
    }
    if (context != NULL) {
        char *raw = jstring_to_utf8(env, context);
        if (raw == NULL) {
            free(lang);
            set_error("%s: could not read context", op);
            return NULL;
        }
        ctx = build_context_text(raw);
        free(raw);
        if (ctx == NULL) {
            free(lang);
            set_error("%s: out of memory reading context", op);
            return NULL;
        }
        if (ctx[0] == '\0') {
            free(ctx);
            ctx = NULL;
        }
    }

    h = handle_acquire(handle);
    if (h == NULL) {
        free(lang);
        free(ctx);
        set_error("%s: invalid handle", op);
        return NULL;
    }

    n = (*env)->GetArrayLength(env, pcm);
    if (n > 0) {
        samples = (jfloat *)malloc((size_t)n * sizeof(jfloat));
        if (samples == NULL) {
            free(lang);
            free(ctx);
            handle_release(h);
            set_error("%s: out of memory copying audio", op);
            return NULL;
        }
        (*env)->GetFloatArrayRegion(env, pcm, 0, n, samples);
        if ((*env)->ExceptionCheck(env)) {
            (*env)->ExceptionClear(env);
            free(samples);
            free(lang);
            free(ctx);
            handle_release(h);
            set_error("%s: could not read audio array", op);
            return NULL;
        }
    }

    lock_lock(&h->lock);
    (void)pin_to_big_cores();

    err[0] = '\0';
    f = tinyasr_file_new(h->models, lang, (uint32_t)beam, err, sizeof(err));
    if (f == NULL) {
        failed = 1;
    } else {
        jsize off = 0;
        const char *piece;

        if (ctx != NULL) {
            tinyasr_file_set_context(f, ctx, NULL, NULL, TINYASR_CONTEXT_SCORE);
            TINYASR_LOGI("%s: context biasing on (%u bytes)", op, (unsigned)strlen(ctx));
        }
        file_started = 1;
        while (off < n && !failed) {
            jsize chunk = n - off;
            if (chunk > TINYASR_PUSH_CHUNK) {
                chunk = TINYASR_PUSH_CHUNK;
            }
            tinyasr_file_push(f, samples + off, (size_t)chunk);
            off += chunk;
            while ((piece = tinyasr_file_next(f)) != NULL) {
                if (append_piece_json(&text, &text_len, &text_cap, piece) != 0) {
                    parse_failed = 1;
                    failed = 1;
                    break;
                }
            }
        }
        if (!failed) {
            tinyasr_file_finish(f);
            while ((piece = tinyasr_file_next(f)) != NULL) {
                if (append_piece_json(&text, &text_len, &text_cap, piece) != 0) {
                    parse_failed = 1;
                    failed = 1;
                    break;
                }
            }
        }
        tinyasr_file_free(f);
        f = NULL;
    }
    lock_unlock(&h->lock);

    if (failed) {
        if (!file_started) {
            set_error("%s: %s", op, err[0] != '\0' ? err : "could not start transcription");
        } else if (parse_failed) {
            set_error("%s: invalid or incomplete result from engine", op);
        } else {
            set_error("%s: %s", op, err[0] != '\0' ? err : "unknown engine error");
        }
        free(text);
        free(samples);
        free(lang);
        free(ctx);
        handle_release(h);
        return NULL;
    }

    result = new_string_utf8(env, text != NULL ? text : "");
    if (result == NULL) {
        set_error("%s: out of memory building result", op);
    }
    free(text);
    free(samples);
    free(lang);
    free(ctx);
    handle_release(h);
    return result;
}

JNIEXPORT jstring JNICALL Java_cl_streambox_tv_voice_TinyAsrNative_transcribe(
    JNIEnv *env, jclass cls, jlong handle, jfloatArray pcm, jstring language, jint beam)
{
    (void)cls;
    return transcribe_common(env, "transcribe", handle, pcm, language, beam, NULL);
}

JNIEXPORT jstring JNICALL Java_cl_streambox_tv_voice_TinyAsrNative_transcribeWithContext(
    JNIEnv *env, jclass cls, jlong handle, jfloatArray pcm, jstring language, jint beam,
    jstring context)
{
    (void)cls;
    return transcribe_common(env, "transcribeWithContext", handle, pcm, language, beam, context);
}

JNIEXPORT void JNICALL Java_cl_streambox_tv_voice_TinyAsrNative_free(
    JNIEnv *env, jclass cls, jlong handle)
{
    tinyasr_handle *h;
    size_t i;
    int found = 0;
    (void)env;
    (void)cls;

    if (handle == 0) {
        return;
    }
    h = (tinyasr_handle *)(intptr_t)handle;
    lock_lock(&g_registry_lock);
    for (i = 0; i < g_handle_count; i++) {
        if (g_handles[i] == h) {
            g_handles[i] = g_handles[g_handle_count - 1];
            g_handle_count--;
            found = 1;
            break;
        }
    }
    lock_unlock(&g_registry_lock);

    if (!found) {
        set_error("free: invalid handle");
        return;
    }
    TINYASR_LOGI("tinyasr handle freed (%p)", (void *)h);
    handle_release(h);
}
