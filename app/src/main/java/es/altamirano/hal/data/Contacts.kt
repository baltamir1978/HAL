package es.altamirano.hal.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * La agenda del móvil, leída directamente (sin abrir Contactos). Se busca en el móvil y al modelo
 * sólo le llega quien coincide: la agenda entera no sale nunca hacia la nube.
 */
object Contacts {
    private const val MAX = 10

    fun search(context: Context, name: String): JSONObject {
        val wanted = name.trim()
        if (wanted.isEmpty()) return JSONObject().put("error", "falta el nombre")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return JSONObject().put("error", "HAL no tiene permiso para leer los contactos (Ajustes de HAL > Permisos)")
        }
        // Una fila por teléfono; se agrupan por persona y se quitan los números repetidos (el mismo con y sin prefijo o espacios).
        val people = LinkedHashMap<String, MutableList<JSONObject>>()
        val seen = HashSet<String>()
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(wanted))
        context.contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL), null, null, Phone.DISPLAY_NAME)?.use { c ->
            while (c.moveToNext()) {
                val person = c.getString(0) ?: continue
                val number = c.getString(1)?.filter { it.isDigit() || it == '+' }.orEmpty()
                if (number.isEmpty() || !seen.add("$person|${number.takeLast(9)}")) continue
                val kind = Phone.getTypeLabel(context.resources, c.getInt(2), c.getString(3))?.toString().orEmpty()
                people.getOrPut(person) { ArrayList() } += JSONObject().put("numero", number).put("tipo", kind)
            }
        }
        if (people.isEmpty()) return JSONObject().put("contactos", JSONArray()).put("nota", "nadie en la agenda coincide con «$wanted»")
        val out = JSONArray()
        for ((person, phones) in people.entries.take(MAX)) out.put(JSONObject().put("nombre", person).put("telefonos", JSONArray(phones)))
        return JSONObject().put("contactos", out).apply {
            if (people.size > MAX) put("nota", "hay ${people.size - MAX} más: pide un nombre más concreto")
        }
    }
}
