package app.truefind.android.login

/**
 * The pictures of Get Started screens 2 and 3 (Welcome.jsx INTRO_SLIDES), from the web code: the SVG in
 * layers (a layer with a drop shadow = the web's feDropShadow on that group), and the words, which the app
 * draws itself in the Calibri-style font at the same places. Generated from Welcome.jsx.
 */
internal object IntroArt {
    class Part(val svg: String, val shadow: Boolean)
    /** SVG text: baseline x/y, size, bold, colour, centred, rotate(rot cx cy) */
    class Txt(val x: Float, val y: Float, val size: Float, val bold: Boolean, val color: Int, val center: Boolean, val rot: Float, val cx: Float, val cy: Float, val s: String)
    class Art(val parts: List<Part>, val dx: Float, val dy: Float, val std: Float, val shadowColor: Int, val texts: List<Txt>)

    /** Get Started screen 2 (owner, 30 Nov: Reconnect instead of the map of people nearby): the Reconnect list —
     *  people you talked to on calls, one locked ("Unlock"), the call lines, and a "Talk again today?" bubble */
    val RECONNECT = Art(
        listOf(
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><rect x="38" y="52" width="314" height="226" rx="24" fill="#FFFFFF"/></svg>""", true),
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><defs><linearGradient id="a1" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#F9A8D4"/><stop offset="1" stop-color="#A855F7"/></linearGradient><linearGradient id="a2" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#93C5FD"/><stop offset="1" stop-color="#6C2BD9"/></linearGradient><linearGradient id="a3" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FDE68A"/><stop offset="1" stop-color="#F97316"/></linearGradient></defs><circle cx="68" cy="84" r="14" fill="#6C2BD9"/><path d="M62 78.5h12a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2h-7l-4 3.2v-3.2h-1a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z" fill="#FFFFFF"/><rect x="262" y="73" width="72" height="22" rx="11" fill="#F1EAFF"/><circle cx="72" cy="132" r="18" fill="url(#a1)"/><rect x="262" y="120" width="72" height="24" rx="12" fill="#F1EAFF" stroke="#E3D3FB" stroke-width="1"/><path d="M271.5 131.5h9a1 1 0 0 1 1 1v5.5a1 1 0 0 1-1 1h-9a1 1 0 0 1-1-1v-5.5a1 1 0 0 1 1-1z M273 131.5v-2.2a3 3 0 0 1 6 0v2.2" fill="none" stroke="#6C2BD9" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/><g transform="translate(100 137) scale(0.45)"><path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z" fill="none" stroke="#6C2BD9" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/></g><line x1="58" y1="160" x2="334" y2="160" stroke="#F1EEF7" stroke-width="1.2"/><circle cx="72" cy="188" r="18" fill="url(#a2)"/><circle cx="322" cy="190" r="11" fill="#6C2BD9"/><g transform="translate(100 193) scale(0.45)"><path d="m16 13 5.223 3.482a.5.5 0 0 0 .777-.416V7.87a.5.5 0 0 0-.752-.432L16 10.5 M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z" fill="none" stroke="#6C2BD9" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/></g><line x1="58" y1="216" x2="334" y2="216" stroke="#F1EEF7" stroke-width="1.2"/><circle cx="72" cy="244" r="18" fill="url(#a3)"/><g transform="translate(100 249) scale(0.45)"><path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z" fill="none" stroke="#DC2626" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/></g></svg>""", false),
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><rect x="26" y="270" width="160" height="32" rx="16" fill="#6C2BD9"/></svg>""", true),
        ),
        0.0f, 8.0f, 8.0f, 0x45200A40.toInt(),
        listOf(
            Txt(90.0f, 89.5f, 15.0f, true, 0xFF1F1235.toInt(), false, 0.0f, 0.0f, 0.0f, "Reconnect"),
            Txt(298.0f, 88.0f, 11.0f, true, 0xFF6C2BD9.toInt(), true, 0.0f, 0.0f, 0.0f, "3 left"),
            Txt(100.0f, 128.0f, 13.0f, true, 0xFF1F1235.toInt(), false, 0.0f, 0.0f, 0.0f, "Riya"),
            Txt(114.0f, 146.0f, 10.5f, false, 0xFF6B6478.toInt(), false, 0.0f, 0.0f, 0.0f, "You called · Voice · 12 min"),
            Txt(286.0f, 136.5f, 11.0f, true, 0xFF6C2BD9.toInt(), false, 0.0f, 0.0f, 0.0f, "Unlock"),
            Txt(100.0f, 184.0f, 13.0f, true, 0xFF1F1235.toInt(), false, 0.0f, 0.0f, 0.0f, "Ananya"),
            Txt(114.0f, 202.0f, 10.5f, false, 0xFF6B6478.toInt(), false, 0.0f, 0.0f, 0.0f, "Called you · Video · 4 min"),
            Txt(322.0f, 194.0f, 11.0f, true, 0xFFFFFFFF.toInt(), true, 0.0f, 0.0f, 0.0f, "2"),
            Txt(100.0f, 240.0f, 13.0f, true, 0xFF1F1235.toInt(), false, 0.0f, 0.0f, 0.0f, "Sana"),
            Txt(114.0f, 258.0f, 10.5f, false, 0xFFDC2626.toInt(), false, 0.0f, 0.0f, 0.0f, "Missed voice call"),
            Txt(312.0f, 240.0f, 10.0f, false, 0xFF8E8BA0.toInt(), true, 0.0f, 0.0f, 0.0f, "2 h ago"),
            Txt(106.0f, 290.5f, 12.5f, true, 0xFFFFFFFF.toInt(), true, 0.0f, 0.0f, 0.0f, "Talk again today?"),
        ),
    )
    val SECURE = Art(
        listOf(
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><defs><clipPath id="s-in"><path d="M195,74 L265,101 V168 C265,214 237,245 195,264 C153,245 125,214 125,168 V101 Z" /></clipPath></defs><g transform="translate(0 -34)"><path d="M195,56 L279,88 V168 C279,222 245,260 195,282 C145,260 111,222 111,168 V88 Z" transform="translate(195 169) scale(1.28) translate(-195 -169)" fill="#A7F3D0" fill-opacity="0.07" /><path d="M195,56 L279,88 V168 C279,222 245,260 195,282 C145,260 111,222 111,168 V88 Z" transform="translate(195 169) scale(1.14) translate(-195 -169)" fill="#A7F3D0" fill-opacity="0.13" /><ellipse cx="195" cy="294" rx="70" ry="6" fill="#03262A" opacity="0.38" /><path d="M195,56 L279,88 V168 C279,222 245,260 195,282 C145,260 111,222 111,168 V88 Z" fill="#34D399" /><path d="M195,74 L265,101 V168 C265,214 237,245 195,264 C153,245 125,214 125,168 V101 Z" fill="#047857" /><rect x="100" y="60" width="95" height="220" clip-path="url(#s-in)" fill="#0E9F6E" /><path d="M195,74 L265,101 V168 C265,214 237,245 195,264 C153,245 125,214 125,168 V101 Z" fill="none" stroke="#FFFFFF" stroke-opacity="0.35" stroke-width="1.5" /><path d="M173,166 V150 A22,22 0 0 1 217,150 V166" fill="none" stroke="#FFFFFF" stroke-width="11" stroke-linecap="round" /><rect x="158" y="160" width="74" height="56" rx="12" fill="#FFFFFF" /><circle cx="195" cy="184" r="6" fill="#047857" /><rect x="191.5" y="186" width="7" height="14" rx="3.5" fill="#047857" /></g></svg>""", false),
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><defs><clipPath id="s-in"><path d="M195,74 L265,101 V168 C265,214 237,245 195,264 C153,245 125,214 125,168 V101 Z" /></clipPath></defs><g transform="translate(0 -34)"><circle cx="262" cy="246" r="27" fill="#FFFFFF" /></g></svg>""", true),
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><defs><clipPath id="s-in"><path d="M195,74 L265,101 V168 C265,214 237,245 195,264 C153,245 125,214 125,168 V101 Z" /></clipPath></defs><g transform="translate(0 -34)"><path d="M262.0,224.0 L267.0,227.2 L273.0,226.9 L275.8,232.2 L281.1,235.0 L280.8,241.0 L284.0,246.0 L280.8,251.0 L281.1,257.0 L275.8,259.8 L273.0,265.1 L267.0,264.8 L262.0,268.0 L257.0,264.8 L251.0,265.1 L248.2,259.8 L242.9,257.0 L243.2,251.0 L240.0,246.0 L243.2,241.0 L242.9,235.0 L248.2,232.2 L251.0,226.9 L257.0,227.2 Z" fill="#6C2BD9" /><path d="M252.5,246.5 L259,253 L272,240" fill="none" stroke="#FFFFFF" stroke-width="4.2" stroke-linecap="round" stroke-linejoin="round" /></g></svg>""", false),
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><defs><clipPath id="s-in"><path d="M195,74 L265,101 V168 C265,214 237,245 195,264 C153,245 125,214 125,168 V101 Z" /></clipPath></defs><g transform="rotate(0 79.0 304.0)"><rect x="33" y="288" width="92" height="32" rx="16.0" fill="#FFFFFF" /><circle cx="49.0" cy="304.0" r="12" fill="#DCFCE7" /><svg x="42.5" y="297.5" width="13" height="13" viewBox="0 0 24 24"><path d="M5 12.5l4.5 4.5L19 7.5" fill="none" stroke="#16A34A" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" /></svg></g></svg>""", true),
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><defs><clipPath id="s-in"><path d="M195,74 L265,101 V168 C265,214 237,245 195,264 C153,245 125,214 125,168 V101 Z" /></clipPath></defs><g transform="rotate(0 178.0 304.0)"><rect x="135" y="288" width="86" height="32" rx="16.0" fill="#FFFFFF" /><circle cx="151.0" cy="304.0" r="12" fill="#EDE9FE" /><svg x="144.5" y="297.5" width="13" height="13" viewBox="0 0 24 24"><rect x="5" y="10.5" width="14" height="10.5" rx="3" fill="#7C3AED" /><path d="M8 10.5V8a4 4 0 0 1 8 0v2.5" fill="none" stroke="#7C3AED" stroke-width="2.4" /></svg></g></svg>""", true),
            Part("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 390 330"><defs><clipPath id="s-in"><path d="M195,74 L265,101 V168 C265,214 237,245 195,264 C153,245 125,214 125,168 V101 Z" /></clipPath></defs><g transform="rotate(0 294.0 304.0)"><rect x="231" y="288" width="126" height="32" rx="16.0" fill="#FFFFFF" /><circle cx="247.0" cy="304.0" r="12" fill="#FFE4E6" /><svg x="240.5" y="297.5" width="13" height="13" viewBox="0 0 24 24"><path d="M6 21V4h11l-1.8 4L17 12H6" fill="none" stroke="#E11D48" stroke-width="2.2" stroke-linejoin="round" stroke-linecap="round" /></svg></g></svg>""", true),
        ),
        0.0f, 8.0f, 7.0f, 0x6603262A.toInt(),
        listOf(
            Txt(68.0f, 308.5f, 12.5f, true, 0xFF1F1235.toInt(), false, 0.0f, 79.0f, 304.0f, "Verified"),
            Txt(170.0f, 308.5f, 12.5f, true, 0xFF1F1235.toInt(), false, 0.0f, 178.0f, 304.0f, "Private"),
            Txt(266.0f, 308.5f, 12.5f, true, 0xFF1F1235.toInt(), false, 0.0f, 294.0f, 304.0f, "Report & block"),
        ),
    )
}
