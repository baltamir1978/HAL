package es.altamirano.hal.data

import android.Manifest
import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.MediaStore
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.telecom.TelecomManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import es.altamirano.common.jarvis.JarvisLink
import es.altamirano.hal.core.Tool
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lo que HAL puede hacer en el móvil. Sale de `Skills` de JarvisDroid (mismas órdenes y mismo JSON),
 * pero aquí lo llama el modelo desde el propio móvil, no el servidor:
 *
 * - **Apps compatibles**: las que declaran un [JarvisLink] (FotoDroid, FMDroid, Tiempo…). Se descubren solas.
 * - **musica**: cualquier reproductor con servicio de Android Auto (Musicolet, VLC…).
 * - **sistema**: llamar, abrir una app, una ruta, una alarma, un temporizador, dejar un SMS escrito.
 * - **contactos**: buscar en la agenda del móvil ([Contacts]).
 *
 * [describe] da la lista (de ahí sale el catálogo de herramientas) y [run] ejecuta una.
 */
object Skills {
    /** Si la pantalla de HAL está a la vista: sólo entonces Android deja abrir otras pantallas. */
    @Volatile var visible = false

    suspend fun describe(context: Context): JSONArray = withContext(Dispatchers.IO) {
        val all = JSONArray()
        for (door in doors(context)) {
            // Una app que aún no reconoce a HAL (droid-common sin actualizar) contesta con SecurityException: se salta.
            runCatching { all.put(call(context, door.authority, "describe").put("paquete", door.packageName)) }
        }
        all.put(CONTACTS).put(SYSTEM).put(MUSIC)
    }

    suspend fun run(context: Context, tool: Tool, args: JSONObject): JSONObject = try {
        when (tool.app) {
            "contactos" -> withContext(Dispatchers.IO) { Contacts.search(context, args.optString("nombre")) }
            "musica" -> music(context, tool.order, args)
            "sistema" -> system(context, tool.order, args)
            else -> withContext(Dispatchers.IO) { linked(context, tool.app, tool.order, args) }
        }
    } catch (e: Exception) {
        JSONObject().put("error", e.message ?: e.javaClass.simpleName)
    }

    // ---- Apps compatibles ----

    private fun doors(context: Context) =
        context.packageManager.queryIntentContentProviders(Intent(JarvisLink.ACTION), 0).mapNotNull { it.providerInfo }

    private fun call(context: Context, authority: String, method: String, arg: String? = null, args: JSONObject? = null): JSONObject {
        val extras = Bundle().apply { putString("args", (args ?: JSONObject()).toString()) }
        val out = context.contentResolver.call(Uri.parse("content://$authority"), method, arg, extras)
        return JSONObject(out?.getString("json") ?: """{"error":"la app no contesta"}""")
    }

    private fun linked(context: Context, pkg: String, order: String, args: JSONObject): JSONObject {
        val door = doors(context).firstOrNull { it.packageName == pkg }
            ?: return JSONObject().put("error", "la app «$pkg» ya no está en el móvil")
        val out = call(context, door.authority, "run", order, args)
        // Lo que la app no puede hacer sin estar delante (BirdDroid: el micrófono) lo pide con «abrir».
        out.optJSONObject("abrir")?.optString("accion")?.takeIf { it.isNotBlank() }?.let { action ->
            out.remove("abrir")
            val opened = open(context, Intent(action).setPackage(door.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "pantalla abierta")
            out.put("pantalla", if (opened.has("error")) opened.getString("error") else "abierta")
        }
        // Pasar archivos al ordenador es cosa del servidor de Jarvis: HAL todavía no lo hace.
        if (out.has("subir")) {
            out.remove("subir")
            out.put("nota", "los archivos NO se han pasado al ordenador: esta versión de HAL no sabe hacerlo")
        }
        return out
    }

    // ---- Contactos ----

    private val CONTACTS = JSONObject(
        """{"app":"contactos","para":"La agenda del móvil.",
        "ordenes":[
         {"orden":"buscar","hace":"Busca en la agenda por nombre y da el nombre completo y los teléfonos de quien coincida. Úsala SIEMPRE antes de llamar o escribir a alguien por su nombre.","args":{"nombre":"el nombre, o parte, de la persona"}}
        ]}""",
    )

    // ---- Reproductores ----

    private val MUSIC = JSONObject(
        """{"app":"musica","para":"Cualquier reproductor de música del móvil que funcione con Android Auto (Musicolet, VLC…). Para la radio usa FMDroid si está en la lista.",
        "ordenes":[
         {"orden":"reproductores","hace":"Qué reproductores hay instalados (paquete y nombre)."},
         {"orden":"explorar","hace":"Lo que hay dentro de un reproductor: sin «id» da la raíz (carpetas, álbumes, listas…) y con «id» lo que cuelga de ese elemento. Para dar con una carpeta o un disco concreto antes de reproducir.","args":{"reproductor":"paquete o nombre (por defecto Musicolet)","id":"el id de un elemento ya explorado (opcional)"}},
         {"orden":"reproducir","hace":"Pone música: con «id» ese elemento (carpeta, disco, canción); con «buscar» lo que el reproductor encuentre (artista, canción, disco); sin nada, sigue con lo último.","args":{"reproductor":"paquete o nombre (por defecto Musicolet)","id":"opcional","buscar":"opcional"}},
         {"orden":"control","hace":"Manda una tecla al reproductor que esté sonando.","args":{"accion":"pausa | seguir | siguiente | anterior | parar"}}
        ]}""",
    )

    private fun players(context: Context) =
        context.packageManager.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0)
            .mapNotNull { it.serviceInfo }.filter { it.packageName != context.packageName }

    private suspend fun music(context: Context, order: String, args: JSONObject): JSONObject {
        if (order == "reproductores") {
            return JSONObject().put("reproductores", JSONArray(players(context).map {
                JSONObject().put("paquete", it.packageName).put("nombre", it.applicationInfo.loadLabel(context.packageManager).toString())
            }))
        }
        if (order == "control") return key(context, args.optString("accion"))
        val want = args.optString("reproductor").ifBlank { "musicolet" }.lowercase()
        val player = players(context).firstOrNull {
            it.packageName.equals(want, true) || it.packageName.contains(want) ||
                it.applicationInfo.loadLabel(context.packageManager).toString().lowercase().contains(want)
        } ?: return JSONObject().put("error", "no encuentro el reproductor «$want» (mira la orden «reproductores»)")
        val id = args.optString("id")
        val search = args.optString("buscar")
        return withContext(Dispatchers.Main) {
            val browser = connect(context, ComponentName(player.packageName, player.name))
            if (browser == null) {
                // El reproductor no deja entrar a otras apps: queda pedírselo como lo haría el asistente del sistema.
                if (order == "reproducir" && id.isEmpty()) return@withContext if (search.isEmpty()) key(context, "seguir") else ask(context, player.packageName, search)
                return@withContext JSONObject().put("error", "${player.packageName} no deja que otras apps exploren su biblioteca; sólo se le puede pedir «reproducir» con «buscar»")
            }
            try {
                when (order) {
                    "explorar" -> JSONObject().put("elementos", children(browser, id.ifEmpty { browser.root }))
                    "reproducir" -> {
                        val controls = MediaControllerCompat(context, browser.sessionToken).transportControls
                        when {
                            id.isNotEmpty() -> controls.playFromMediaId(id, null)
                            search.isNotEmpty() -> controls.playFromSearch(search, null)
                            else -> controls.play()
                        }
                        // Un momento para que arranque y poder decir qué suena de verdad.
                        delay(1500)
                        val now = MediaControllerCompat(context, browser.sessionToken).metadata?.description
                        JSONObject().put("ok", true).put("sonando", listOfNotNull(now?.title, now?.subtitle).joinToString(" — "))
                    }
                    else -> JSONObject().put("error", "no sé qué es «$order»")
                }
            } finally {
                browser.disconnect()
            }
        }
    }

    /** Se conecta al reproductor como lo hace Android Auto. null si no deja o no contesta. Hay que llamarla en el hilo principal. */
    private suspend fun connect(context: Context, service: ComponentName): MediaBrowserCompat? {
        val done = CompletableDeferred<Boolean>()
        val browser = MediaBrowserCompat(context, service, object : MediaBrowserCompat.ConnectionCallback() {
            override fun onConnected() { done.complete(true) }
            override fun onConnectionFailed() { done.complete(false) }
            override fun onConnectionSuspended() { done.complete(false) }
        }, null)
        browser.connect()
        if (withTimeoutOrNull(8000) { done.await() } == true) return browser
        runCatching { browser.disconnect() }
        return null
    }

    private suspend fun children(browser: MediaBrowserCompat, parent: String): JSONArray {
        val done = CompletableDeferred<List<MediaBrowserCompat.MediaItem>>()
        val callback = object : MediaBrowserCompat.SubscriptionCallback() {
            override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowserCompat.MediaItem>) { done.complete(children) }
            override fun onError(parentId: String) { done.complete(emptyList()) }
        }
        browser.subscribe(parent, callback)
        val items = withTimeoutOrNull(8000) { done.await() }.orEmpty()
        browser.unsubscribe(parent, callback)
        // Con bibliotecas grandes no cabe todo: los primeros y cuántos quedan fuera.
        return JSONArray(items.take(MAX_ITEMS).map {
            JSONObject().put("id", it.mediaId).put("titulo", it.description.title?.toString().orEmpty()).apply {
                it.description.subtitle?.let { s -> put("detalle", s.toString()) }
                put("tipo", if (it.isBrowsable) "carpeta" else "pista")
            }
        }).apply { if (items.size > MAX_ITEMS) put(JSONObject().put("aviso", "hay ${items.size - MAX_ITEMS} más que no se muestran")) }
    }

    /** «Pon tal cosa» al reproductor por la vía del asistente: abre su pantalla, así que sólo vale con HAL a la vista. */
    private fun ask(context: Context, pkg: String, search: String): JSONObject {
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).setPackage(pkg)
            .putExtra(SearchManager.QUERY, search).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return open(context, intent, "pedido a $pkg que ponga «$search» (no puedo comprobar si lo ha encontrado)")
    }

    private fun key(context: Context, action: String): JSONObject {
        val code = when (action.lowercase()) {
            "pausa", "pausar" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "seguir", "reproducir", "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "siguiente" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "anterior" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "parar" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return JSONObject().put("error", "acción desconocida: pausa, seguir, siguiente, anterior o parar")
        }
        val audio = context.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return JSONObject().put("ok", true)
    }

    // ---- Sistema ----

    private val SYSTEM = JSONObject(
        """{"app":"sistema","para":"Funciones del propio móvil.",
        "ordenes":[
         {"orden":"llamar","hace":"LLAMA ya a un número: la llamada sale sola, sin tocar nada. Si sólo tienes el nombre, busca antes el número con contactos__buscar.","args":{"numero":"el teléfono, con prefijo si se sabe","nombre":"a quién, para el aviso (opcional)"}},
         {"orden":"abrir","hace":"Abre una app instalada.","args":{"app":"nombre o paquete"}},
         {"orden":"ruta","hace":"Abre la navegación GPS hacia un sitio y empieza a guiar. Con Waze salvo que Bruno nombre otra.","args":{"destino":"dirección o nombre del lugar","con":"waze, maps u otra (por defecto waze)"}},
         {"orden":"ver","hace":"Abre un enlace (web o de una app).","args":{"uri":"el enlace"}},
         {"orden":"alarma","hace":"Pone una alarma.","args":{"hora":"0-23","minuto":"0-59","texto":"opcional"}},
         {"orden":"temporizador","hace":"Pone una cuenta atrás.","args":{"segundos":"duración en segundos","texto":"opcional"}},
         {"orden":"sms","hace":"Deja un SMS ESCRITO en la app de Mensajes para que Bruno lo envíe con un toque (HAL aún no los envía solo). Abre pantalla.","args":{"numero":"el teléfono","texto":"el mensaje"}}
        ]}""",
    )

    private fun system(context: Context, order: String, args: JSONObject): JSONObject = when (order) {
        "abrir" -> {
            val want = args.optString("app").lowercase()
            val pm = context.packageManager
            val all = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo }
            val found = all.firstOrNull { it.packageName.equals(want, true) || it.loadLabel(pm).toString().lowercase() == want }
                ?: all.firstOrNull { want.isNotBlank() && it.loadLabel(pm).toString().lowercase().contains(want) }
            val launch = found?.let { pm.getLaunchIntentForPackage(it.packageName) }
            if (launch == null) JSONObject().put("error", "no encuentro ninguna app «$want»")
            else open(context, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "abierta ${found.loadLabel(pm)}")
        }
        "ruta" -> route(context, args.optString("destino"), args.optString("con").lowercase())
        "ver" -> open(context, Intent(Intent.ACTION_VIEW, Uri.parse(args.optString("uri"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "abierto")
        "alarma" -> open(
            context,
            Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, args.optInt("hora")).putExtra(AlarmClock.EXTRA_MINUTES, args.optInt("minuto"))
                .putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("texto")).putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            "alarma puesta a las %d:%02d".format(args.optInt("hora"), args.optInt("minuto")),
        )
        "temporizador" -> open(
            context,
            Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, args.optInt("segundos"))
                .putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("texto")).putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            "temporizador en marcha",
        )
        "llamar" -> dial(context, args.optString("numero"), args.optString("nombre"))
        "sms" -> {
            val number = args.optString("numero").filter { it.isDigit() || it == '+' }
            if (number.isBlank()) JSONObject().put("error", "falta el número")
            else open(
                context,
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).putExtra("sms_body", args.optString("texto")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                "SMS escrito en Mensajes: falta que Bruno pulse enviar",
            )
        }
        else -> JSONObject().put("error", "no sé qué es «$order»")
    }

    /** Llamar sin abrir el marcador: `TelecomManager.placeCall` coloca la llamada directamente. */
    private fun dial(context: Context, raw: String, name: String): JSONObject {
        val number = raw.filter { it.isDigit() || it == '+' }
        if (number.isBlank()) return JSONObject().put("error", "falta el número")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            return JSONObject().put("error", "NO se ha llamado: HAL no tiene permiso para llamar (Ajustes de HAL > Permisos)")
        }
        return try {
            context.getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", number, null), Bundle())
            JSONObject().put("ok", true).put("hecho", "llamando a ${name.ifBlank { number }}")
        } catch (e: Exception) {
            JSONObject().put("error", "no se ha podido llamar (${e.message ?: e.javaClass.simpleName})")
        }
    }

    /** La navegación: con Waze salvo que Bruno pida otra; si no está, la que el móvil tenga. */
    private fun route(context: Context, dest: String, with: String): JSONObject {
        if (dest.isBlank()) return JSONObject().put("error", "falta el destino")
        val q = Uri.encode(dest)
        fun installed(pkg: String) = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        val waze = Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=$q&navigate=yes")).setPackage(WAZE)
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$q")).setPackage(MAPS)
        val any = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$q"))
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))
        val wanted = when {
            with.contains("maps") || with.contains("google") -> listOf(maps to "Google Maps", waze to "Waze")
            with.isBlank() || with.contains("waze") -> listOf(waze to "Waze", maps to "Google Maps")
            else -> emptyList()
        }
        val pick = wanted.firstOrNull { (i, _) -> installed(i.`package`!!) }
            ?: listOf(any to "el navegador del móvil", geo to "la app de mapas").first { (i, _) -> i.resolveActivity(context.packageManager) != null || i === geo }
        return open(context, pick.first.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "navegación a «$dest» abierta en ${pick.second}")
    }

    private const val WAZE = "com.waze"
    private const val MAPS = "com.google.android.apps.maps"

    /**
     * Abre una pantalla. Android sólo lo deja con HAL a la vista y, si no, lo bloquea SIN avisar: por
     * eso se comprueba antes y se dice que no se ha abierto, en vez de contestar «abierto» a ciegas.
     * Siendo HAL la pantalla de inicio, casi siempre lo está.
     */
    private fun open(context: Context, intent: Intent, done: String): JSONObject = try {
        if (visible) {
            context.startActivity(intent)
            JSONObject().put("ok", true).put("hecho", done)
        } else {
            JSONObject().put("error", "NO se ha abierto: HAL no está a la vista y Android no deja abrir pantallas desde el fondo")
        }
    } catch (e: Exception) {
        JSONObject().put("error", "no hay ninguna app que lo atienda (${e.javaClass.simpleName})")
    }

    private const val MAX_ITEMS = 80
}
