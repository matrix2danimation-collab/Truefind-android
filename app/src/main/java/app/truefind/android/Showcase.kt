package app.truefind.android

import androidx.core.content.edit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Showcase profiles (owner, 2 Dec 2026: "कम से कम 20 डेमो प्रोफाइल डाल दे… देखते लूँ कैसा लगता है"): made-up people
 * so the owner can see how the pages look when they are full — 20 in Home's Online, 20 in #New, 20 chats in
 * Reconnect and 20 in the Weekly Top list. Only on the owner's own phone (an account with role "admin"); real
 * members never see them, and nothing is sent to the server. A tap on one says it is a demo instead of calling.
 * Their ids start with "show-".
 */
object Showcase {
    @Volatile private var real = false
    /** test photos only (the emulator's made-up app, extra tf_showcase) */
    @Volatile var test = false
    // never in the Play Store build (launch, 15 Dec 2026): made-up people must not show in the app people download
    val on: Boolean get() = BuildConfig.SELF_UPDATE && (real || (Demo.on && test))
    private const val PREF = "tf_showcase"

    fun init(ctx: Context) { real = !Demo.on && ctx.getSharedPreferences("tfhome", 0).getBoolean(PREF, false) }

    /** after the account is read: on only for the admin (the owner) */
    fun setFor(ctx: Context, me: JSONObject?) {
        val v = !Demo.on && me?.optString("role") == "admin"
        if (v != real) { real = v; ctx.getSharedPreferences("tfhome", 0).edit { putBoolean(PREF, v) } }
    }

    fun isShow(p: JSONObject?): Boolean = p?.optString("id")?.startsWith("show-") == true || p?.optString("user_id")?.startsWith("show-") == true
    fun isShowId(id: String) = id.startsWith("show-") || id.startsWith("u:show-")
    const val SAY = "Demo profile — only you can see it (for looking at the design)"

    private val girls = listOf(
        "Riya Sharma" to "Delhi", "Ananya Gupta" to "Mumbai", "Priya Singh" to "Jaipur", "Sneha Verma" to "Lucknow", "Pooja Yadav" to "Rohtak",
        "Kavya Nair" to "Kochi", "Simran Kaur" to "Amritsar", "Neha Joshi" to "Pune", "Anjali Mishra" to "Varanasi", "Isha Patel" to "Ahmedabad",
        "Muskan Khan" to "Bhopal", "Divya Reddy" to "Hyderabad", "Tanya Arora" to "Chandigarh", "Shruti Das" to "Kolkata", "Aarti Chauhan" to "Dehradun",
        "Nisha Rawat" to "Gurugram", "Komal Saini" to "Panipat", "Megha Iyer" to "Chennai", "Ritu Malik" to "Hisar", "Sakshi Jain" to "Indore",
        "Payal Thakur" to "Shimla", "Aditi Kulkarni" to "Nagpur", "Mansi Bhatia" to "Ludhiana", "Khushi Pandey" to "Patna", "Jyoti Rana" to "Karnal",
        "Rashmi Sinha" to "Ranchi", "Swati Desai" to "Surat", "Preeti Goyal" to "Agra", "Bhavna Rao" to "Bengaluru", "Ishita Sen" to "Guwahati",
        "Tanvi Shah" to "Vadodara", "Kirti Negi" to "Haridwar", "Shalini Dubey" to "Kanpur", "Nikita Bansal" to "Sonipat", "Vaishnavi Pillai" to "Thrissur",
        "Ayesha Siddiqui" to "Aligarh", "Ritika Grover" to "Faridabad", "Sonam Bisht" to "Nainital", "Lavanya Menon" to "Mysuru", "Harleen Gill" to "Jalandhar",
    )
    private val boys = listOf(
        "Aarav Sharma" to "Delhi", "Rohan Gupta" to "Mumbai", "Kabir Singh" to "Jaipur", "Vivek Verma" to "Lucknow", "Aman Yadav" to "Rohtak",
        "Arjun Nair" to "Kochi", "Gurpreet Singh" to "Amritsar", "Rahul Joshi" to "Pune", "Aditya Mishra" to "Varanasi", "Harsh Patel" to "Ahmedabad",
        "Imran Khan" to "Bhopal", "Karthik Reddy" to "Hyderabad", "Mohit Arora" to "Chandigarh", "Sourav Das" to "Kolkata", "Ankit Chauhan" to "Dehradun",
        "Nikhil Rawat" to "Gurugram", "Deepak Saini" to "Panipat", "Vignesh Iyer" to "Chennai", "Sahil Malik" to "Hisar", "Yash Jain" to "Indore",
        "Varun Thakur" to "Shimla", "Omkar Kulkarni" to "Nagpur", "Manav Bhatia" to "Ludhiana", "Ravi Pandey" to "Patna", "Sunny Rana" to "Karnal",
        "Abhishek Sinha" to "Ranchi", "Parth Desai" to "Surat", "Tarun Goyal" to "Agra", "Kiran Rao" to "Bengaluru", "Ayan Sen" to "Guwahati",
        "Dhruv Shah" to "Vadodara", "Lakshay Negi" to "Haridwar", "Shubham Dubey" to "Kanpur", "Rajat Bansal" to "Sonipat", "Akhil Pillai" to "Thrissur",
        "Faizan Siddiqui" to "Aligarh", "Kunal Grover" to "Faridabad", "Pankaj Bisht" to "Nainital", "Rohit Menon" to "Mysuru", "Jaspreet Gill" to "Jalandhar",
    )
    private fun iso(minAgo: Long): String = IsoTime.isoUtc(System.currentTimeMillis() - minAgo * 60000)

    /** the people shown to a viewer: the other gender (girls for a boy, boys for a girl) */
    private fun list(viewerGirl: Boolean) = if (viewerGirl) boys else girls
    private fun photo(viewerGirl: Boolean, i: Int) = MemberPortraits.numbered(!viewerGirl, i)

    /** one made-up person; [k] 0–19 online now, 20–39 joined in the last days (#New) */
    private fun person(viewerGirl: Boolean, k: Int): JSONObject {
        val (name, city) = list(viewerGirl)[k]
        val online = k < 20 || k % 3 == 0
        return JSONObject().put("id", "show-$k").put("user_id", "show-u$k").put("full_name", name).put("name", name)
            .put("gender", if (viewerGirl) "male" else "female").put("age", 19 + (k * 7) % 9).put("city", city)
            .put("is_online", online).put("verified", k % 4 != 3)
            .put("created_date", iso(if (k < 20) (40L + k) * 24 * 60 else (k - 20L) * 95 + 12))
            .put("week_talk_minutes", 2400 - k * 57)
            .put("photo", photo(viewerGirl, k))
    }

    /**
     * 40 people: 20 online (Online) and 20 who just joined (#New). Made once and kept 10 minutes (3 Dec 2026): Home
     * asked for them on every server answer, and making 40 people with their dates each time held the screen.
     */
    fun people(viewerGirl: Boolean): List<JSONObject> = kept(if (viewerGirl) 0 else 1) {
        (0 until 40).map { person(viewerGirl, it) }.also { crystalAarav(viewerGirl, it[0]) }
    }

    /**
     * Crystal Glow on a demo profile (owner, 8 Dec 2026: "उसके एक डेमो वाली प्रोफाइल पर एक पर लगा के भी दिखा … इसका नाम
     * कुछ भी रख दे, आरव रख दे"): the first Online card is Aarav, in his own face, with the Crystal Glow ring — on a boy's
     * Home too (there the demo people are girls, so he is put in their place, with no gender that would hide him).
     * His face is the very Aarav of the owner's Crystal Glow picture, same face and pose (8 Dec morning).
     */
    private fun crystalAarav(viewerGirl: Boolean, p: JSONObject) {
        if (!viewerGirl) p.put("full_name", "Aarav Sharma").put("name", "Aarav Sharma").put("gender", "").put("city", "Delhi")
            .put("photo", MemberPortraits.chosen("Aarav"))
        p.put("card_face", TrueFindArt.path("Aarav")).put("card_style", "pr_crystal")
    }

    private class Kept(val at: Long, val list: List<JSONObject>)
    private val keep = arrayOfNulls<Kept>(4)
    /** [make]'s list, made again only after 10 minutes (only the main thread asks) */
    private fun kept(slot: Int, make: () -> List<JSONObject>): List<JSONObject> {
        val now = android.os.SystemClock.elapsedRealtime()
        keep[slot]?.let { if (now - it.at < 10 * 60_000L) return it.list }
        val l = make()
        keep[slot] = Kept(now, l)
        return l
    }

    /** the Weekly Top answer: 20 made-up people with this week's minutes (2 h … ) */
    fun weekly(viewerGirl: Boolean): JSONObject {
        val arr = JSONArray()
        var mins = 1860
        for (i in 0 until 20) {
            arr.put(person(viewerGirl, i).put("week_rank", i + 1).put("week_talk_minutes", mins).put("week_earned_inr", mins * 3 - (i % 3) * 17))
            mins -= if (i < 3) 140 else 37 + (i % 4) * 6
        }
        return JSONObject().put("ok", true).put("top", arr).put("me", JSONObject().put("rank", 48).put("minutes", 96).put("earned_inr", if (viewerGirl) 288 else 0).put("among", if (viewerGirl) "creators" else "boys"))
    }

    private val lines = listOf(
        "Hii 😊 kaise ho?" to false, "Kal phir baat karte hain" to true, "Haha sach me? 😂" to false, "Good night 🌙" to false,
        "Aapki awaaz bahut achhi hai" to true, "Free ho to call karo" to false, "Main abhi office me hoon" to false, "Okay, see you 👋" to true,
        "Chai pe chalein? ☕" to false, "Thank you, maza aaya baat karke" to false, "Kya kar rahe ho?" to false, "Sunday ko free hoon" to true,
        "Movie kaisi lagi?" to false, "Haan bilkul 🙂" to true, "Kal ka plan kya hai?" to false, "Miss you yaar" to false,
        "Achha suno…" to false, "Gaana bhejo na koi" to true, "Busy thi, sorry 🙏" to false, "Hello ji 👋" to false,
    )

    /**
     * 20 Reconnect chats (the list's own answer shape, getChats). Kept 10 minutes like [people]: made anew on every
     * load, their times changed each time, so Reconnect's whole list was made again on every load (3 Dec 2026).
     */
    fun chats(viewerGirl: Boolean): List<JSONObject> = kept(if (viewerGirl) 2 else 3) { makeChats(viewerGirl) }
    private fun makeChats(viewerGirl: Boolean): List<JSONObject> = (0 until 20).map { i ->
        val k = (i * 7) % 40
        val (name, _) = list(viewerGirl)[k]
        val (text, mine) = lines[i]
        val at = iso((i * i * 9L) + 15)
        JSONObject().put("match_id", "show-m$i").put("open", true).put("opened_by", "")
            .put("unread", if (!mine && i % 3 == 0) 1 + i % 4 else 0).put("typing", i == 1)
            .put("other", JSONObject().put("user_id", "show-u$k").put("name", name).put("photo", photo(viewerGirl, k)).put("verified", i % 4 != 3))
            .put("last", JSONObject().put("text", text).put("mine", mine).put("read", i % 2 == 0).put("at", at))
            .put("last_message_at", at)
            .put("last_call", JSONObject().put("id", "show-call$i").put("type", if (i % 3 == 0) "video" else "voice").put("status", "ended").put("seconds", 60 + i * 47).put("at", at).put("started_at", at).put("mine", i % 2 == 0))
    }
}
