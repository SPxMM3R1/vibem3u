/**
 * Interpretación local de comandos de voz en español para VibeM3U (rama Labs).
 *
 * <p>Todo este paquete es Java puro: no importa Android, no usa red, modelos ni EPG real. El
 * texto que entrega {@code TinyAsrNative}/VoiceEngine se convierte en una intención y el
 * llamador decide qué hacer. Archivos:
 * <ul>
 *   <li>{@link cl.streambox.tv.voice.VoiceCommandParser}: {@code parse(texto)} → {@code VoiceIntent}.</li>
 *   <li>{@link cl.streambox.tv.voice.VoiceIntent}: acción + campos, contrato completo en su Javadoc.</li>
 *   <li>{@link cl.streambox.tv.voice.VoiceChannelIndex}: empareja canales por nombre, número y
 *       categoría (y {@code resolve(intent)} para zapeo/filtros).</li>
 *   <li>{@link cl.streambox.tv.voice.SpanishNumbers}: números hablados y secuencias de dígitos
 *       (0–999).</li>
 *   <li>{@link cl.streambox.tv.voice.VoiceText}: normalización sin tildes/puntuación,
 *       muletillas, detección de pregunta de guía y sufijos de calidad.</li>
 *   <li>{@link cl.streambox.tv.voice.VoiceCategories}: categorías de canales ({@code group}) y
 *       alias.</li>
 *   <li>{@link cl.streambox.tv.voice.VoiceGenres}: géneros de EPG con los mismos slugs que
 *       {@code cl.streambox.tv.EpgCategories}.</li>
 * </ul>
 *
 * <h2>Receta de integración</h2>
 * <pre>
 * VoiceIntent intent = VoiceCommandParser.parse(textoReconocido);
 * switch (intent.action()) {
 *     case ZAP_CHANNEL:
 *     case FILTER_CATEGORY: {
 *         List&lt;VoiceChannelIndex.Match&gt; matches = index.resolve(intent);
 *         // matches.get(0) es el mejor; si está vacío, avisar que no se encontró.
 *         break;
 *     }
 *     case EPG_GENRE:
 *     case EPG_CHANNEL:
 *     case EPG_NOW: {
 *         // No se resuelve EPG acá. El llamador consulta la EPG con:
 *         //   tipo    = intent.filmsOnly() ? "movie" : intent.seriesOnly() ? "series" : null
 *         //   géneros = intent.genre() == null ? ninguno : [intent.genre()]
 *         //   canal   = intent.query()/intent.channelNumber() (filtro opcional)
 *         //   ventana = intent.later(), intent.seconds(), intent.hours()
 *         break;
 *     }
 *     default: // acciones directas de reproducción/UI
 * }
 * </pre>
 * El índice debe construirse solo con los canales visibles: los de adultos y cualquier oculto
 * los excluye el llamador antes de armar la lista de {@code Candidate}. El índice y el parser
 * no deciden visibilidad.
 *
 * <h2>Contrato de {@code ZAP_CHANNEL}</h2>
 * <ul>
 *   <li>{@code category != null}: pedido por categoría («pon música» → {@code category} y
 *       {@code query} valen {@code musica}). El llamador resuelve primero por categoría; si no
 *       hay canales de esa categoría, puede intentar {@code search(query)} por si existe un
 *       canal con ese nombre.</li>
 *   <li>{@code category == null}: canal concreto. {@code query} es el nombre normalizado
 *       («ponme ESPN 2» → {@code espn 2}), o una referencia numérica: {@code canal 13} si se
 *       dijo «canal 13»/«canal trece», {@code 13} si se dijo «pon el trece». {@code
 *       channelNumber} es el número exacto cuando lo hay ({@code -1} si no).</li>
 *   <li>Para resolver: {@code index.search(query)} prefiere un canal llamado exactamente
 *       «Canal 13» si existe y si no el número 13; {@code index.matchNumber(13)} fuerza el
 *       número. «canal 1» nunca resuelve a «Canal 10». {@code index.resolve(intent)} aplica
 *       esta política.</li>
 *   <li>Singular/plural y verbo distinguen zapeo de filtro: «pon música» y «canal de música»
 *       (o «pon el canal de música») zapean la categoría; «canales de música»,
 *       «solo canales de música» y «muéstrame noticias» filtran; «pon noticias» zapea la
 *       categoría. «muéstrame ESPN» o «ver ESPN» son zapeo por nombre.</li>
 * </ul>
 *
 * <h2>Contrato de las preguntas de guía (EPG)</h2>
 * <p>El parser no consulta la EPG: solo dice qué buscar. El llamador debe aplicar la ventana:
 * <ul>
 *   <li>{@code intent.later()}: {@code false} = la ventana parte ahora (incluye el programa
 *       actual); {@code true} = se piden programas posteriores al actual.</li>
 *   <li>{@code intent.seconds()}: desplazamiento explícito desde ahora; {@code -1} si no se
 *       dijo («en 2 horas» → 7200; «en media hora» → 1800). Si es {@code >= 0}, la ventana
 *       empieza en {@code ahora + seconds}; si es {@code -1} y {@code later}, se salta el
 *       actual.</li>
 *   <li>{@code intent.hours()}: largo de la ventana. {@code 0} = solo el instante de inicio
 *       (lo que está al aire ahora). Valores que produce el parser:
 *       <ul>
 *         <li>«¿qué películas de acción hay?» → {@code EPG_GENRE}, {@code genre="action"},
 *             {@code filmsOnly=true}, {@code later=false}, {@code seconds=-1}, {@code hours=3}:
 *             <b>ahora + próximas 3 horas</b>. Es la ventana por defecto de «hay»/«dan» sin
 *             adverbio: incluye lo que está al aire y lo que empieza dentro de 3 h.</li>
 *         <li>«¿qué deportes hay ahora?» → {@code EPG_GENRE}, {@code genre="sports"},
 *             {@code hours=0} (solo lo que está al aire).</li>
 *         <li>«¿qué dan ahora en TVN?» → {@code EPG_CHANNEL}, {@code query="tvn"},
 *             {@code hours=0}.</li>
 *         <li>«¿qué dan después en HBO?» → {@code EPG_CHANNEL}, {@code query="hbo"},
 *             {@code later=true}, {@code seconds=-1}, {@code hours=3}.</li>
 *         <li>«¿qué hay en 2 horas?» → {@code EPG_NOW}, {@code later=true},
 *             {@code seconds=7200}, {@code hours=3}.</li>
 *         <li>«¿qué películas hay en las próximas 2 horas?» → {@code EPG_GENRE},
 *             {@code filmsOnly=true}, {@code later=false}, {@code hours=2}.</li>
 *       </ul>
 *   </li>
 *   <li>Campos: {@code query} es el canal pedido (EPG_CHANNEL) o el filtro de canal opcional
 *       (EPG_GENRE: «¿qué películas de acción hay en HBO?» → {@code query="hbo"}); {@code
 *       channelNumber} es su número si lo hay; {@code genre} es un slug de
 *       {@link cl.streambox.tv.voice.VoiceGenres} (mismos valores que {@code EpgCategories}:
 *       {@code action}, {@code sports}, {@code science_fiction}, {@code family}…);
 *       {@code filmsOnly} corresponde al tipo {@code movie} y {@code seriesOnly} a {@code
 *       series} de {@code EpgCategories}.</li>
 *   <li>Frases de momento del día («esta noche», «en la tarde») y «en vivo»/«en directo» se
 *       ignoran para la ventana; no se convierten en canal. Solo se modelan ahora, después y
 *       N horas/minutos. El máximo de ventana es 24 h.</li>
 * </ul>
 *
 * <h2>Límites</h2>
 * <p>Una orden por frase; si hay varias, se aplica la primera regla del orden de
 * {@link cl.streambox.tv.voice.VoiceCommandParser}. No se interpreta negación: una frase que
 * empieza con «no»/«nunca»/«tampoco» queda {@code UNKNOWN}. «quita el silencio», «cierra
 * opciones/fuentes» y «subtítulos» a secas también quedan {@code UNKNOWN} (no hay acción o es
 * ambiguo). Las categorías y géneros fuera de las tablas de {@code VoiceCategories}/
 * {@code VoiceGenres} no se adivinan. Las preguntas de guía sin «qué»/«cuál» («¿qué hay?» sí;
 * «¿qué se transmite en TVN?» no) y las de hora del día no están cubiertas. La resolución
 * final de nombres ambiguos y de EPG es del llamador.
 */
package cl.streambox.tv.voice;
