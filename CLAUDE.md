# Owner's fixed design rules (do not change unless the owner asks)

- Video call button (Home Online / #New ticket cards, `TicketCards.kt` `VIDEO_K`): **black** (#15141F). It was changed
  in palette passes more than once and the owner had to ask again (7 Dec 2026). Never recolour it on your own.
- Shine on Home: **Join** no longer shines or beats (owner, 8 Dec 2026 11:50) and since 12:18 it is his pick 7 **"Corner tab"**: a
  still white tab flush with the Video Lounge box's right edge, raised 14 dp off its bottom (in line with the faces), both left
  corners round (10 dp, his pick B, 8 Dec 18:28) with a straight upright edge between, "JOIN →" in purple; short plain press. (Before that only Join shone: 7A, heartbeat + white shine.) No shine on the big
  lounge box, the Share / Collect button or anything else (7 Dec 2026). Owner's own later asks: the game line's **PLAY**
  gets a reflection sweep as the electricity reaches it (8 Dec 2026). One thing the owner asked for himself later that
  day: the **wallet's TF coin** has a soft light crossing it, like a reflection (`WalletTicket.kt` `ShineCoin`).
- Wallet (7 Dec 2026, night): the white **ticket** (`WalletTicket.kt`, his pick "7" of eight designs) — TF coin picture,
  coins, dashed tear line, purple "+" — and the **same on every page that shows a wallet**: Home, Explore, Live, Expert
  Talk; Reconnect's "N token left" chip is drawn as the same ticket. Always the TF coin picture, never another coin.
- LIVE ROOM tag: white-on-glass with a **red, blinking** dot that sends out a soft ring (8 Dec 2026; it was green on
  7 Dec). GAME ROOM tag (live game rooms): green dot, blinking. The game line's **PLAY** is the Aurora pink square (8 Dec 2026;
  the old game box's Play was white).
- Home lounges (8 Dec 2026): no "Video Lounges" heading; the Video Lounge box in **Aurora Glass** (his design 1: violet → magenta run, cyan and pink
  soft lights, glass sheen; gold-orange Join) running **edge to edge** (no side space, square edges); under it the
  **game line** from the owner's own drawing — no box, no border, Aurora colours: a **black game controller with Xbox-coloured buttons** (Y yellow, B red, A green, X blue; from his picture) with an **RGB light under it** that slides through the colours and breathes → wire → five faces → wire → a
  square **PLAY** (Aurora pink run, white word; no green dot on the first face — removed 8 Dec 2026) with a red live light blinking at its corner; **electricity** crackles
  down the wires to PLAY, no game name. Then the Share / Free Coins strip unchanged.
- Home's profile cards (8 Dec 2026): the Crystal Glow ring stands **still** there (no light going round); the LIVE ROOM red
  dot is bigger (10 dp across) with a plainer blink; the game controller is 72 dp across.
- Home Live box (8 Dec 2026, 20:03–21:19): one tall Aurora "Late Night Talks" box (262 dp; no Join tab, no small faces,
  no "Open now"); its bottom is a row of the people live now whose rooms still have a free seat (full rooms and my own
  left out), each a 68 dp photo in its profile ring (Bronze when none), red LIVE tag with a blinking white dot (21:23), name under it; the row moves left
  by itself, a finger stops it and pushes it either way, it moves again ~2 s after. With nobody live: the app's faces,
  opening the Live page. The voice wave 74 × 34 dp; soft VIBGYOR lights breathe in the box's glow. The game line under it.
- Earn Coins (owner, 9 Dec 2026): the Live box's voice wave is replaced by a round glass **"Earn Coins"** pill (TF coin)
  that opens the Wallet. The Wallet's very bottom has **Earn Coins**: since 28 Dec 2026 only Share & Earn (nothing to
  collect any more) — a friend who joins with my link and buys anything (coin pack or Reconnect plan) gives me 10 coins;
  only the sharer is paid (backend: Truefind repo referral.ts).
- Home, 11 Dec 2026 (owner): the game line, the Live box's "Earn Coins" and its voice wave are off Home (nothing at its top right);
  Random match is off Home — in its place two square tiles (`HomeSquares.kt`): **Games** (violet, white pad, glow ring,
  sparkles, "Play • Compete • Win", no arrow) and **Share True Find** (the Share strip's cream box, TF coin, brown title,
  "Get N coins" deep gold + green, green Share — only the button shares). The round Games button is gone (12 Dec 2026; it was black and opened into a line). Online / #New tickets don't press in; only their Voice / Video / Chat button does. The Games tile's pad rocks left ↔ right (1.2 s a swing), its four buttons light in turn,
  and the light/reflection under it steps through VIBGYOR with each swing (11 Dec 23:18).
- (Until 23 Dec 2026; white until 28 Dec; since then the purple stage — see "His picks of 28 Dec 2026, evening" below.)
  Call screens (owner, 11 Dec 2026: his pick 10 "Night Highlights" of ten call themes): every call screen — Random
  Match's finding screen (`MatchStage`), Explore's calling screen (`CallStageView`), the call's stage, the voice and
  video call (`CallView`), the incoming call (`IncomingView`) — is the dark night page `CallKit.nightPage()` (#120F2A with
  three soft violet / pink / sky lights), white words, lavender brand and talk bars (`CallKit.N_*`), thin lavender rings,
  a flat dark panel (#231C4D, no snow), the dark "100% Safe & Secure" pill; the strip over the phone's buttons is dark
  while one is up (`CallKit.nightShown`). The sheets over a call keep their white cards.
  12 Dec 15:02: the Games tile is his colour "Top Games" picture (`games_tile_color.jpg`: teal → navy → magenta,
  cubes and the small ring out, the old black picture's bold white words kept); before that it was the black picture (`games_tile_black.jpg`, cubes and the
  small ring taken out, the black blots on the pad's edges mended; no moving pad any more) — its stars twinkle like his FRND
  video: each big star flares in turn (white core, thin long glints), small four-point sparkles pop round the pad; the Share tile shows his 3D TF coins picture
  (`share_coins.png`, coins only).
- Home's Online / #New profile rings (owner, 13 Dec 2026, his pick "G" of eight flat rings): one plain flat ring in the
  card's button colour, no metal / shine / shadow, plain green dot with a white edge (`TicketCards.kt` `FlatRing`).
  Same day, later: the flat ring is gold / silver / bronze by her level (flat colours, no level = bronze); Crystal Glow keeps its own ring.
- Control Center (owner, 14 Dec 2026: "एप्लीकेशन के अंदर जो कंट्रोल सेंटर है ना उसको उठा दे"): it is **not in the app any
  more** — the admin panel is on the website, **truefindapp.com/admin** (WhatsApp OTP + 2-step code; source in the
  Truefind repo, `website/admin`). The app has no Control Center screen, no Settings item for it; anything that opens
  `/admin` (the owner's alert notifications, the "Maintenance is ON" pill) opens the website panel in a browser tab
  (`MainActivity.openAdminPanel`). Don't bring an admin screen back into the app.
- Home's Online / #New cards (owner, 16 Dec 2026): the profile circle is bigger (92, was 76; `HOME_PHOTO`) and the card's top
  12 taller (`HOME_LIFT`); the face is NOT zoomed — it grows only with the circle (he said no to a face zoom).
- Home's Online / #New cards (owner, 16 Dec 2026, later): the top behind the photo is a very light colour of her ring
  fading to white; a card with no ring keeps its soft colour by place. Since 16 Dec evening the light colour is read from
  each ring's own picture (`TrueFindArt.ringTint`), so every template (Platinum, Emerald, Ruby…) has its own. Explore's
  tickets are the same: no doodles, top in its ring's light colour (`FeedView.ticketPic(tier)`).
- Explore (owner, 16 Dec 2026, night): a person's own template (her bought ring, the feed's `card_style`) shows round her
  photo there as on Home (the ring picture), with its light colour on the ticket; no template → gold / silver / bronze by place.
- Home's Live cards (owner, 22 Dec 2026, his pick **3 "Purple stage"** of six; `LiveDeck.kt`): one wide card at a time —
  **Live Talk** (blue) · **Live Dance** (pink) · **Live Singing** (green; colours and glitter look from his three pictures, his pick 1, 28 Dec 2026) — the 3D friend a little out of the card's top,
  Fredoka title, white pill button, next card peeking at the right; they go round by themselves (4 s) and by a finger. Under
  them the live faces of the **front card's** rooms (round, thin red ring, LIVE). "LIVE · N rooms" = the real count; never a
  made-up LIVE. A tap opens the Live page on that list. No black cards (they looked foreign to the app). **Games stays
  below** (`HomeActivities`: Games and Share only). The faces say LIVE under all three (28 Dec 2026): only on somebody
  really live (an admin also sees the server's test hosts).
- Home's Live cards and live faces, smoothness (owner, 22 Dec 2026: "हैंग ना हो"): each card is painted **once** into a picture off
  the main thread (`LiveDeck.paintCard`); only the LIVE tag's dot blinks over it. A live face is **one view** (`HomeLounges.LiveFace`),
  made a few at a time; the row has 2 copies. Don't put per-frame redraws back on them. Speed test: set `scalelive` (24 rooms of each kind).
- Open Chat (owner, 22 Dec 2026; `OpenChatScreen.kt`, server function `openChat`): one chat for everyone, the bar's **4th tab in
  Expert Talk's place**. Its sign is his pick 1, the **white globe bubble on a purple rounded square** (`OpenChatArt`) — never in a
  circle, never another colour, the **same when the tab is not open**. The page never says the price on Send, how many people read a
  text, or how many are here ("ये मत दिखा, बिल्कुल नहीं"). A tap on a person shows **only Reconnect** (no voice / video call). Every girl
  sees "N free texts left today"; when they are over she goes on with **coins right in the chat**, one line over the box says so once (owner, 31 Dec 2026).
  **No wait between two texts, a text looks sent at once** (never pale, never "still going"); at most **200 texts** are shown and kept. A text **3 people** reported goes off every phone and to the admin's Reports (fewer: only the reporter stops seeing that person). Swipe = reply, one tap = Edit · Copy, two taps = ❤️, long press = emojis + Reply / Copy / **Delete
  message** (others: Report / Block). 200 words at most; no numbers, no contact details, no abuse in any language (the server checks).
  No pop-up about the price (owner, 23 Dec 2026: "हटा दे इसको"): a boy sees one small line, "Each text uses 1 coin · OK", over the
  box only until OK or his first text. Old /expert-talk links open Open Chat (23 Dec 2026: the server
  has closed Expert Talk, its page was empty).
- **Logo (final, owner, 23 Dec 2026):** six sound bars with the verified badge in front, **TRUE** in dark ink, **FIND** in purple —
  drawn in `Brand.kt` (`BrandLogo`), the same on every page that shows a logo (first page, sign-up, Live Dance, the status pages,
  Delete account). App icon: the bars and the badge in the logo's purple on white (owner, 28 Dec 2026) (`ic_launcher_bg/_fg.xml`); the notification mark
  (`ic_stat_tf.xml`) has the same shapes. The heart with a "T", the slanted "True Find" with a heart and the round "True Find" with a
  red heart are the old logos: never bring them back, never draw another logo beside this one. Picture test: set `icon`.
- **One look for the whole app (owner, 23 Dec 2026: "हर जगह का यूआई एकदम एक जैसा होना चाहिए"):** `One.kt` holds it — every page,
  pop-up, button, box to type in, switch and short message takes its colours, title letters, corners and pieces from there. A new page is
  made of `One.bar` / `One.tabBar`, `One.title` / `One.section` (Fredoka), `One.card`, `One.btn`, `One.field`, `OneSeg`, `One.sheetHead`,
  `One.dialogCard` / `OneDialog`, `One.menuRow`, `OneToast`; nothing draws its own purple, corner or button. In short: white page · one
  purple #6C4BFF · titles in Fredoka, all other words in Lato · flat pill buttons (purple main, white second, red delete; green only for
  paying, collecting, going online) · Voice purple, Video black, Chat pink on Home's cards · a round white Back / X · pop-ups from below
  white with a small grabber, title left, X right · the phone's own grey boxes are not used.
  Kept as they were on purpose: Home's Live cards, tickets and rings, the wallet ticket, Open Chat, the bar, the gold share strip, the
  black New user offer, the purple balance / earnings cards, the dark live rooms and Live Dance rooms, the girl's navy "Finding match"
  page (until 28 Dec 2026). The call pages are the purple stage since 28 Dec 2026 (below).
  Never `canvas.drawColor` in a page's `onDraw`: a hidden page is still drawn, and Explore's painted every other page white.
- **Explore (owner, 28 Dec 2026, his approved picture "Welcome Style + TF"; `FeedView.kt`, `FeedArt.kt`):** the first page's look on **white**, no cards:
  open faces on their soft shapes in three sizes (146 / 124 / 98 of a 390 wide picture), light dotted lines and voice waves between them, name with its dot
  and the city under each face. Top and bottom keep only a **light white haze, 40 %** of the first picture's (more looked blurred to him). Here and there a small
  outlined **"TF"** in pink / orange / red / green: **3, at most 4, on the whole screen**, far apart, moving with the faces so none lies on a face or a name — never fill
  the page with them. No glitter, no coloured background (he tried it and left it). The face goes in under the finger; its mark (Voice purple, Video black) or
  the face calls at once by that mark. The faces are `assets/explore` (400 px). The drift is unchanged.
- **Live Dance is open (owner, 28 Dec 2026): its video goes through Cloudflare** like Live's (`LoungeVideo(dance = true)` → `CfLounge` → the
  server's `liveRtc`; no Agora in Dance). The lives dancing are the "Live Dance" list of the Live page; the + there opens the same camera page
  (`LiveSheets.goLiveDance`); `/dance` alone goes there. An entry pays the host 10 coins = ₹2, like a gift, and a dance runs at most 90
  minutes, so it never costs more than it brings (server: `shared/danceCost.ts`; change a fee, a size or the length only with that test).
- **Rooms with no one live (owner, 24 Dec 2026):** the Live page's Live, Singing and Live Dance lists show the same "Coming soon"
  (`LiveSoon.kt`: the kind's 3D friend, "Coming soon", one line) when nobody is live; the Go Live button stays.
- **Singing room (owner, 24 Dec 2026, approved picture; `SingStage.kt`, `VideoRoomViews.sing`):** white page, the mic band on top (his pick 2, "Sound Waves"),
  **one host**, under it **4 people left and 4 right** (2 × 2 each), the mic band again, then the chat as in every live. No "Team A / B".
  Video or audio only. The other live rooms stay dark and as they were.
- **Live Dance room (owner, 24 Dec 2026, his pick A, locked; `DanceRoomPage.rebuildDuel`):** white page, one dancer in the upper half, one
  in the lower, VS between, comments under them. Not side by side.
- **Opening screen (owner, 29 Dec 2026, his pick 2 "बैंगनी पर्दा" of five; the bottom wave of 24 Dec is gone, he disliked it):** the phone
  shows the logo's six bars in white on purple the moment the app is tapped (`open_mark.xml`, `open_bg`, `Theme.TrueFind.Open`); `OpeningView`
  carries on from the same place and size: the bars move, the purple page closes like a round curtain into the logo's badge, the bars take
  their own colour, the name comes, then it fades into the page (about 1.7 seconds in all; pages get ready under it). Only when opened by
  the icon: never over a call, a tapped notification or a link. A touch ends it. Phone animations off = the finished logo, still. Test: set
  `open` (Android 14), `open30` (Android 11).
  25 Dec 2026 ("हैंग ना हो एक सेकंड के लिए भी"): it runs on a surface and thread of its own; the page is drawn only once the logo stands. Never
  move it back to a normal view's `onDraw`: the pages getting ready hold the main thread for up to 0.8 s on his phone. It paints on a plain
  (software) canvas: a hardware one shares its drawing thread with the pages. Checks: sets `scaleopen30` (eight ways), `scaleleak30`
  (closed windows must not stay in memory: anything registered for the window is taken back in `onDestroy`), `scalehome30`.
  29 Dec 2026: Home pressed while the opening runs, on Android 11 and older, left the purple page standing for good (20 of 55). There the opening
  ends in `onPause` (`OpeningView.leaving`: the surface is wiped first) and the window is made anew (`MainActivity.freshWindow`). Don't take either
  out. Left over: back within a moment, the phone itself may hold the window's drawing for some seconds, then it heals. Checks: `scaleloop30`,
  `scaleloop`, `scaleloopc30` (the same without the opening).
- **Reconnect requests (owner, 24 Dec 2026; since 28 Dec 2026, his approved picture, short rows):** a call where nobody reconnected
  waits on top of Reconnect, **one short row per person**: face, name, "12 min · 1 min ago", a small light-red **✕ (Reject)** and the
  **green Reconnect** (no "Reconnect with Riya?", no big two-button card: three of them pushed the chats off the screen). The rows pile
  up (5, 7, 10 …) and the chats move down; a row goes only when it is rejected or reconnected, never by time. No All / Unread switch. Reconnect sends "Hi 👋" by itself to that very person and opens
  that chat; a boy has **2 free messages** (the Hi + one), then a token; 1 token = 1 person. After a call nobody reconnected in, both
  phones get "Reconnect with …"; when one of them reconnected, nobody does. Gifts in every chat are paid with **True Find coins**
  (one wallet; the old "secret" wallet is never read or charged for them).
- **Rooms with no one live (owner, 24 Dec 2026):** the Live page's Live, Singing and Live Dance lists show the same "Coming soon"
  (`LiveSoon.kt`: the kind's 3D friend, "Coming soon", one line) when nobody is live; the Go Live button stays.
- **Bottom bar (owner, 28 Dec 2026, after YouTube's bar; `NavBar.kt`):** 48 dp high, white, five plain black
  line icons of one thickness — Home · Explore · Live · Open Chat · Reconnect; **no names under
  the icons** (owner, 28 Dec 15:24); only the open tab sits in a soft grey box, its icon filled. **Explore reads the same for boys and girls** (search sign; a girl's still opens her Go Online page, and a small
  green dot sits on it while she is online). No purple, no dot under the name, no moving Live sign (its middle dot is red), and in the bar
  Open Chat is a plain globe (its purple square sign stays on the Open Chat page itself).
- **Starting a live (owner, 28 Dec 2026, his approved pictures, after YouTube's way; `GoLive.kt`, /live/start):** the Live page's **white
  round +** (right, over the bar) opens the camera page at once — no form: X, Flip / Mic / Camera with words, the live's name already
  filled in with **Edit** (title, description, category, language), white **Go live**, and at the foot Live Dance · Live
  Talk · Live Singing (a dance starts here too: two dancers unless Edit picks another kind; its line says the entry price). Go live counts **3, 2, 1**. The host's own live has one line on top: red LIVE · time · watchers ·
  Requests · **Finish**; the **6 small seats are always there for the host too** (he said so himself; never hide the empty ones); at the
  foot chat, Mic, Flip, Share, ⋯ (camera off is in ⋯). A singing room (8 seats) and Live Dance (2 dancers) keep their own pages. After
  Finish: "Live ended" with real numbers from the server (`recapOf` in liveRoom), never made up. No YouTube logo or name anywhere.
- **His five yeses of 28 Dec 2026 (from the UI UX review):**
  - Wallet's coin packages stand **smallest first** (₹15, ₹60, ₹149 … ₹49,999): no ribbon, no struck-out price, a small green "20% OFF"
    under the price (only the true discount), "Most popular" with a purple edge; "Transaction history" is only the round button at the
    top right. The New user offer box is as it was.
  - Become a Host / Creator, "What you need": a **green tick only on what is really done**, an empty circle on the rest.
  - One Reconnect button in calls: the **light purple pill with the two chat bubbles**, in the voice and in the video call (no round
    one with the word under it). A call without video is a "**Voice call**" everywhere, never "Voice chat".
  - Login, under the OTP boxes: "A 6-digit code will be sent on WhatsApp" in grey, "✓ Code sent on WhatsApp" in green only once it has
    gone; the empty boxes' lines a little darker.
  - **A tap on Voice, Video or Random calls at once** — no "Find someone?" question before a call anywhere (only the phone's own
    microphone / camera question the first time).
- **His picks of 28 Dec 2026, evening (all put into the app that day):**
  - **Profile card, 6 A** (`PersonCard.kt`): the open face comes out of the top of the white pop-up; name, Online · city, talk time,
    Voice purple, Video black with their price. No grabber, the part over it is see-through.
  - **A new member's free coins, 9 B** (`GiftSheet.kt`): a **scratch card**, once, only for a new member; the number is always the
    server's setting (`daily_coins`), never a written one. **Nothing to collect every day**: no Collect on Home or in the Wallet; Home's
    gold strip has only Share and "10 coins when a friend buys" (the server's reward); only its button shares.
  - **Every empty page says "Coming soon"** with one of the 3D friends (`ComingSoon`): Reconnect, Explore, the live lists.
  - **All call pages, 12 C "purple stage"** (`Stage.kt`): finding, calling, ringing, incoming, voice, video with a camera off — Home's
    Live card as big as the page, the 3D friend (or the member's own photo in a soft shape) standing on it, the white sheet with name,
    price and buttons under it; the purple goes up behind the phone's clock. In a video call the other camera fills the stage. Order of
    the buttons: Mute · Video · Speaker · End.
  - **Call ended, 11 B** (`CallEnded.kt`): a ticket with the face, talk time and coins (she: ₹ earned), and **the stars in it**: no second
    pop-up after a call. One or two stars show "Something wrong? Report …".
  - **Go Online: first page 13 A, online page 13 C, and 13 C's slide button on both** (`GoOnlineScreen.kt`, `FindingScreen.kt`,
    `SlideButton.kt`): "Slide to go online" / "Slide to go offline"; a tap only shows how it slides.
  - **My money, 14 B** (`MoneyPages.kt`): one page for cash, new earnings, the last 7 days and history; History and a creator girl's My
    Dashboard are not pages of their own. Withdraw has its own big keys (no phone keyboard); "Start earning" (`EarnSteps`) shows what is
    done and what is left before she can earn.
  - The faces are the app's twelve friends, big and cut out (`Friends.kt`, `assets/truefind/busts`), always in their own colour and shape.
- **His points of 28 Dec 2026, 22:52:**
  - **No games in the app at all** (code, pictures, page, bar button, call sign: gone; `/games…` links open Home) and **no Expert Talk** (its
    pages are gone; its links open Open Chat). Home ends with **Share True Find only**. Don't bring either back unless he asks.
    (`games/GameVoice.kt`, `games/GameApi.kt`, `games/Svg.kt`, `games/LucideData.kt` stay: the microphone question and the drawing of signs use them.)
  - Login: a tap on the code boxes always does something (asks for the number, sends the code, or opens the keys); six digits are
    checked by themselves; the WhatsApp sender is woken when the page opens (`wakeSender`).
  - Transactions opens at once: 12 rows first, more as the finger comes near them (`addTxRows`). Never build the whole history before it shows.
  - A page that loads shows **its own outline** (`TfShimmer`: `rows`, `packs`, `chat`, `faces`, `profilePage`), never a round loader or a blank page.
  - The coins at the top of a call are whole coins, always the whole number.
- **Loading sign (owner, 29 Dec 2026, his pick 5 "भरता रंग" of seven):** the logo's six sound bars, pale, with the colour rising in them
  and sinking again — **without the verified badge** (he took it out himself). One place: `Brand.drawLoading` / `LoadArc`; `TfLoader`, `WSpinner`,
  `DotsSpinner` all draw it; never a round ring of the phone's own (`ProgressBar`). Pull-to-refresh keeps its own round arrow. Set `scaleloader`.
- **His picks of 29 Dec 2026, 17:26 (they take the place of what is said above about the same things):**
  - **Wallet sign, F** (`WalletTicket.kt`), the same on every page: TF coin and the number, "coins" small under it, a purple round + beside
    it. No white ticket, no tear line. White words and a glass + on dark pages. Reconnect's "N / token left" is the same sign.
  - **Wallet's foot, B** (`WalletEarn.kt`): purple stage "Bring a friend, get N coins" (the server's number), two friends, white Share; under
    it Secure · Instant · Private, Help & support, the terms line.
  - **Home's end: the golden "Share True Find" box, A** (`HomeActivities.kt`): cream-gold, the 3D coins at the right, black Share.
  - **Home, the row of faces under the Live cards leads to Open Chat** (`HomeLounges.LiveStrip`): red ring as before, the red tag says
    **"Open Chat"** (not LIVE); a tap opens Open Chat. The row slides slowly by itself, always: it never stops, jumps or changes when the
    Live cards change.
  - **The bar's Live tab, 3** (`NavBar.NavLiveFace`): a face in a turning red ring with a small LIVE under it; the real live hosts' faces one
    after another, the app's friends when nobody is live (he was asked and wants exactly this, LIVE word too: 29 Dec 2026, 19:17). The other four stay plain black line icons.
  - **Open Chat, C "floating talk"** (`OpenChatFloat.kt`): white page, open faces left and right, bubbles with a tail in the person's
    colour, mine purple at the right; a new one pops up out of the face. **Then faces and bubbles stand quite still**
    (owner, 30 Dec 2026: "ये avatar move नहीं होने चाहिए, हिल रहे हैं"; the soft floating is gone, don't bring it back).
    **A dotted line joins a face only to its own bubble** (owner, 31 Dec 2026, 14:08; `OwnLine`), never one person's face to another's.
    Only the few "TF" marks (and the two small waves) are there from the start.
    **Typing** (same day, his picture; `TypingDots`): while I type I see my own face with three moving dots at the right; the others see
    **one** sign for all who type (one or ten), only the dots: no face, no name. Nobody types = no sign. The server never says who (`typing` of openChat).
  - **My avatar: the app's own 3D friends, each changed part by part** (`AvatarPage.kt`, `AvatarMake.kt`, `assets/truefind/parts`; owner, 30 Dec 2026:
    "हर एक अवतार को कस्टमाइज होना चाहिए … हेयर, बाल, मूछ, दाढ़ी, सभी कुछ", "अवतार का फोटो ही सेम रहना चाहिए"): the avatar big on the purple stage on its own colour; tabs
    Avatar · Hair · Moustache · Glasses · Clothes · Headphones · Background (girls: Earrings, Bindi), six pictures of my own avatar with
    that part, the colours under them. The pieces are cut out of the twelve friends' pictures: the face stays the friend's. **Only what the twelve wear
    already** (owner, 15:52: "किसी पर नया बियर्ड का डिजाइन नहीं लेके आना, जो भी फिलहाल है उसी के ऊपर करना है"): no beard, no new moustache, no other new piece. **Never faces drawn by code** (he threw that maker of 29 Dec out). Kept as "av-" + 11 letters + b / g (server: `shopCatalog.ts`,
    a check on `UserProfile`): the order of the parts never changes, new ones go at the end. An untouched friend stays the friend. Profile's box says "Customise avatar".
    **Finish (owner, 1 Jan 2027: "फिनिशिंग अच्छे से नहीं आ रही … नेक भी ख़राब"):** every piece was cut again from the friends' own pictures with a smooth
    edge; the **neck goes with the clothes** (`neck_<face><clothes>`, that opening's own neck in the face's skin colour), the hair behind the ears and the
    hood / headphones behind the neck are pieces of their own (`hairback`, `bodyback`, `phonesback`). A new piece must leave no gap in any of the 432 mixes.
    **Only what was changed changes (owner, 1 Jan 2027, 21:24, two films):** everything not touched stays the friend's own picture, pixel for pixel; the
    pieces lie at that friend's own size and height (`HEAD_AT`, `BODY_AT`), so face, neck and shoulders never jump. The tabs' pictures show the whole
    person (nothing cut off), or a small round-cornered portrait for earrings, bindi, moustache and glasses.
    **One neck length (owner, 2 Jan 2027, 14:17, eight pictures: "कोई लंबी नाड़ वाला … किसी की छोटी नाड़ … बालों से ये कपड़े कट रहे हैं"):** other clothes or
    other hair are fitted to the friend's own neck (`RISE`, `COLLAR`, `NECK_AT`; the face never moves, the clothes do). Long hair and the plait are a
    piece of their own over the clothes but under the chin (`lock`), the curls fall behind the shoulder (`hairback`): a collar is never cut by hair.
  - **Get started is black.** Every page and pop-up that loads shows its own outline (`TfShimmer`, also `form`, `board`, `room`, `inSheet`).
  - A member with no picture at all: a white head and shoulders on the soft shape (`OpenFace`), never a bare patch of colour.
- **The connected voice call, 12 B "both together"** (owner, picked 28 Dec 2026 night, put in 29 Dec; `CallPair.kt`): **white, no purple once the
  call is connected** — the other person big at the top right, me at the lower left, the wave of voice bars between us moving with whoever
  talks, a soft halo behind the one who talks; length at the left, Reconnect and the price beside me, the four buttons in a white card. **Since 30 Dec 2026
  (he sent the film again: "ऑडियो कॉलिंग पर ये लगानी है") every page of a voice call is this one, from the first moment**: finding, calling, ringing,
  incoming, declined, no answer (`CallWait`, in `Stage.Page.voice`). The purple stage is only for video calls now. Set `voicewait`.
- **Home's gold Share strip on top stays** (owner, 29 Dec 2026, 19:17), also with the golden box at Home's end.
- **Sign-up on the purple stage (owner, 29 Dec 2026, 20:59: his pick B "बैंगनी स्टेज", all five pages; `LoginStage.kt`, `WelcomeSteps.kt`,
  `VoiceStep.kt`):** each page is the purple stage (white logo, step dots, title with its second part in yellow) with the app's **own avatars
  showing what to do**, and a white sheet under it: the girl in the armchair holds up a phone with the code (number) · the girl's finger
  points at the six boxes (code; "Edit" = the number again) · the two point at Male (green) and Female (pink) · the girl speaks into a
  microphone, the line to read in her bubble (girls only) · the girl / boy holds a card on which the typed name and the age appear (profile).
  Number and code are one step with two looks, so the keyboard stays up. **Boys have no voice page** (the "not required" page is gone).
  "Stop and check" opens after 4 seconds, else it stops at 8. He threw out four quite different login designs (C–F): never change these
  avatars for others. The pictures are read beside the page and let go when sign-up is over (`StageArt`). Checks: sets `login`, `login30`,
  `loginsmall`, `loginwalk`, `loginwalk30`, `scalelogin`.
- **One brand everywhere (owner, 30 Dec 2026: "एक जैसा फ़ॉन्ट साइज, एक जैसा कलर … ब्रांडेड यूआई"):**
  - **Word sizes stand on two ladders** (`One.step`, `One.titleStep`): Lato 11 · 12 · 13 · 14 · 15 · 16 · 18 · 20 · 22, Fredoka 16 · 18 · 20 · 22 · 24 · 28 · 32.
    `Tf.t`, `T36.t`, `Ui.text`, `LK.t` and `One.title` put any size on them by themselves; nothing under 11. Main buttons are `One.BTN` = 54 high.
    Labels in sentence case ("Edit profile", "End call"). The foot of Profile and Settings is the final logo, never grey words.
  - **The strip behind the phone's clock takes the page's own colour (his pick 10 A; `ClockStrip.kt`)**: white over white (dark clock), purple
    over the purple stage, dark over a camera, dimmed under a pop-up. It looks at the big views itself; a page that paints itself in `onDraw`
    says what goes on behind the clock (`UnderClock`). The navy of 3 Dec is gone: don't bring it back.
  - **Avatars that mean something** (`Poses.kt`, `assets/truefind/poses`): unplugged cable, wrench, shrug, phone with an arrow, coins, hourglass,
    shield, headset, two dancers. Use these, in this look; no other drawing beside them.
  - **Message pages, 1 C** (`AppStatus.statusPage`): No internet, We'll be back soon, Something went wrong, New update are alike: very light page,
    logo, the avatar rising out of a white card.
  - **After a payment, 2 B** (`WalletScreen.showResult`): done, on its way and failed are alike: white page, avatar between two voice waves, words,
    the receipt's lines; "Start talking" (Home) and "Back to wallet" (the coins fly there).
  - **Reconnect plans, 5 B** (`ReconnectSheet.kt`): a white pop-up from below, three upright cards, the picked one bigger and purple, a yellow "Popular".
  - **A member's My dashboard, 6 A** (`DashScreens.member`): purple card "You have talked for …" with his avatar, last 7 days, plan, three numbers.
    The days come from the server (`talk_week` of getDashboard), never made up. A girl who earns keeps My money.
  - **Profile, 7 C** (`ProfileScreen.renderNow`): white card with the avatar out of its top, three numbers, the bio; Edit / Share profile; four coloured
    boxes (Weekly top creators, My dashboard / My money, My avatar, Bring a friend). **Log out is in Settings only.**
  - **Become a Host / Creator, 8 A** (`PApply`): avatar with the shield, "Three small steps", the steps in one card.
  - **Help & support, 9 A** (`PInfo`): purple stage with the girl at the headset; New message · Email us; the questions open with a tap.
- **Live Dance: only the one who makes the room dances (owner, 30 Dec 2026: "वही डांस कर पाएगा, ना किसी को ऐड कर सकता है"):** no battles, no teams, no
  votes, nobody can be added; everyone else watches (one entry, songs, hearts, gifts, chat). The server makes every dance "solo", also for an older app.
  The room is white with one big picture (`rebuildSolo`); the page before it is **3 B**, Home's pink card with one dancer (girl or boy as the host).
  This takes the place of "two dancers unless Edit picks another kind" and of the 1-vs-1 room above (its code stays, no room uses it).
- **His list of 1 Jan 2027, 19:04 ("उसको ठीक कर … अपडेट डाल देना"; these take the place of what is said above about the same things):**
  - **No "Coming soon" on an empty page** (`ComingSoon`, `LiveSoon`): the same friend, but it says what is so — "No one is online right now", "No one is
    live / dancing / singing right now", "No chats yet" — and a line under it. Google Play could take "Coming soon" for an unfinished app.
  - **The bar's Live tab: the word LIVE only while somebody is really live** (`NavLiveFace.someone`). The faces in the turning red ring stay as they were.
  - **No codes in front of a person** ("(JOIN_TIMEOUT)", "(429 · getWallet)"): only plain words; the codes go to App Health.
  - Blocked users and Friends who joined show a face on its soft shape, never a letter. "It is on its way" of Withdraw has the avatar with the hourglass,
    like the Wallet's. No word "photo" where members have only avatars; old photos on the server are not shown.
  - **Lost frames** (`FrameRescue`, `PageHost.away`): a screen that stands still because Android lost its next frame is woken in about half a second
    (asked again, then drawn by hand); only if that fails the app starts afresh. While the app is away nothing on its pages asks for a frame. Set `stall`.
  - Explore: lines, waves, TF marks and call signs are finished pictures, the drift draws in every other frame (`FeedView.makePictures`). Same look.
- **His words of 2 Jan 2027:**
  - **Reconnect plans are the pop-up 5 B everywhere** (`ReconnectSheet`): the "N tokens left" sign, the Wallet's "Reconnect", a chat, a profile, a call. The
    Wallet's old plan tickets are not shown any more. **Never for a girl** (Reconnect is free for her): no pop-up, no Coins / Reconnect switch, no plan card.
  - **Smallest withdrawal ₹40** (`WData.MIN_WITHDRAW`; the server: updateMyProfile, the same number).
  - A severely hot phone draws the small moving things at most ~30 times a second (`Heat.every`).
