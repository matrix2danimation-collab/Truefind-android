package app.truefind.android

import org.json.JSONArray
import org.json.JSONObject

/** Resolves public display pictures only. Never writes a profile, gallery or message attachment. */
object MemberPortraits {
    private const val PREFIX = "asset:truefind/avatars/"
    fun bundled(value: String?) = value != null && value.startsWith(PREFIX) && value.endsWith(".jpg") &&
        TrueFindArt.canonical(value.removePrefix(PREFIX).removeSuffix(".jpg")) != null
    fun chosen(name: String?) = TrueFindArt.selected(name)?.let { "asset:$it" }
    fun numbered(girl: Boolean, index: Int): String {
        val group = if (girl) TrueFindArt.women else TrueFindArt.men
        return "asset:" + TrueFindArt.path(group[Math.floorMod(index, group.size)])
    }

    /**
     * The picture of someone on the call page: the one that came with the call, else the same illustrated face the
     * app's cards show for this member (nobody who has not chosen an avatar is a grey figure there; 23 Dec 2026).
     */
    fun ofCall(photo: String, id: String, girl: Boolean): String =
        photo.ifEmpty { if (id.isEmpty()) "" else "asset:" + TrueFindArt.face(girl, id) }

    // Remap the original demo art too, including references from the previous version's read cache.
    fun artwork(value: String): String {
        val path = value.removePrefix("asset:")
        if (path.startsWith("truefind/avatars/") && path.endsWith(".jpg")) {
            val id = path.removePrefix("truefind/avatars/").removeSuffix(".jpg")
            val mapped = chosen(id) ?: return value
            return if (path == value) mapped.removePrefix("asset:") else mapped
        }
        if (!path.startsWith("home/faces/")) return value
        val file = path.substringAfterLast('/').removeSuffix(".jpg")
        val mapped = when {
            file == "aarav_crystal" -> chosen("Aarav")!!
            file.length == 3 && file[0] in "gb" -> numbered(file[0] == 'g', file.drop(1).toIntOrNull() ?: return value)
            else -> return value
        }
        return if (path == value) mapped.removePrefix("asset:") else mapped
    }

    private val rooms = setOf("liveRoom", "liveDance")
    private val routes = rooms + setOf("getOnlineNow", "getDiscoverProfiles", "getChats", "getDashboard",
        "follow", "getRecentActivity", "getInvitations", "getMapProfiles", "openChat", "startChat",
        "weeklyTop", "reconnect", "claimRandomMatch", "getStories", "sendMessage", "referral")
    private val demoWomen = setOf("Ananya", "Sara", "Mira", "Tara", "Aditi", "Meera", "Zoya", "Priya",
        "Nisha", "Soniya", "Pooja", "Sneha", "Neha", "Ishita", "Kavya", "Simran", "Aarohi", "Riya", "Anjali")

    fun resolve(route: String, data: JSONObject) {
        if (route !in routes) return
        val room = route in rooms
        fun visit(obj: Any?, depth: Int) {
            if (depth > 8) return
            when (obj) {
                is JSONArray -> for (i in 0 until obj.length()) visit(obj.opt(i), depth + 1)
                is JSONObject -> {
                    if (obj.has("photo") || obj.has("photo_thumb") || obj.has("card_avatar")) {
                        bind(obj, room)
                    }
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k == "photos" || k == "images" || k == "reels" || k == "photo_queue" || k == "photo_thumbs") continue
                        val v = obj.opt(k)
                        if (v is JSONObject || v is JSONArray) visit(v, depth + 1)
                    }
                }
            }
        }
        visit(data, 0)
    }

    private fun bind(p: JSONObject, room: Boolean) {
        val raw = p.optString("photo", "")
        val id = p.optString("user_id", "")
        val name = p.optString("name", "").substringBefore(' ')
        val selected = chosen(p.optString("card_avatar", ""))
        val placeholder = raw.startsWith("https://api.dicebear.com/") || raw.startsWith("asset:home/faces/")
        val display = when {
            selected != null -> selected
            raw.startsWith("asset:home/faces/") -> artwork(raw)
            !placeholder && (raw.isNotBlank() || p.optString("photo_thumb", "").isNotBlank() ||
                p.optString("profile_picture", "").isNotBlank()) -> return
            id.isBlank() || name.isBlank() || name == "Profile" -> return
            else -> {
                val demo = room && (id.startsWith("demo") || placeholder)
                val girl = when (p.optString("gender", "").lowercase()) {
                    "m", "male", "boy" -> false
                    "f", "female", "girl" -> true
                    else -> if (demo) name in demoWomen else HomeRules.hash(id) % 2L == 1L
                }
                "asset:" + TrueFindArt.face(girl, if (demo) name else id)
            }
        }
        p.put("photo", display)
        p.put("photo_thumb", display)
    }
}
