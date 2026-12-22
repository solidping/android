package io.solidping.app

import org.json.JSONException
import org.json.JSONObject

/** This phone as a notification contact of the user in one organization. */
data class Contact(val contactUid: String, val routeUid: String, val subscription: String) {
    companion object {
        fun encode(contacts: Map<String, Contact>): String = JSONObject().apply {
            contacts.forEach { (org, c) ->
                put(org, JSONObject().put("contact", c.contactUid).put("route", c.routeUid).put("sub", c.subscription))
            }
        }.toString()

        fun decode(json: String?): Map<String, Contact> = try {
            val all = JSONObject(json ?: "{}")
            all.keys().asSequence().associateWith { org ->
                val c = all.getJSONObject(org)
                Contact(c.getString("contact"), c.getString("route"), c.getString("sub"))
            }
        } catch (_: JSONException) {
            emptyMap()
        }
    }
}
