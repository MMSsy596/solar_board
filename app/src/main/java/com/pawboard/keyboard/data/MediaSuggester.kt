package com.pawboard.keyboard.data

import com.pawboard.keyboard.engine.TypoCorrector

/**
 * Fast, offline contextual sticker & animated GIF recommender.
 * Matches diacritic-folded Vietnamese & English keywords/phrases against
 * SolarBoard's 60 built-in stickers and 36 animated GIFs.
 */
object MediaSuggester {
    private data class Rule(
        val keywords: List<String>,
        val itemIds: List<String> // sticker IDs or "gif_<filename>"
    )

    private val RULES: List<Rule> = listOf(
        // Viral Meme Trends
        Rule(listOf("khong", "ko", "k", "no", "nope", "tu choi", "dech"), listOf("gif_meme_no.gif", "m_no")),
        Rule(listOf("dech so", "khong so", "so gi", "deal with it", "ngau"), listOf("gif_meme_dealwithit.gif", "m_desonhe")),
        Rule(listOf("khinh", "khinh bi", "side eye", "liếc", "liec", "xeo"), listOf("gif_meme_sideeye.gif", "m_khinhbi")),
        Rule(listOf("vo tri", "votri", "ngao", "stare", "trong rong", "dot"), listOf("gif_meme_stare.gif", "m_votri")),
        Rule(listOf("bonk", "go dau", "danh", "đánh"), listOf("gif_meme_bonk.gif", "m_bonk")),
        Rule(listOf("on ma", "on", "fine", "this is fine", "chap nhan", "khong sao"), listOf("gif_meme_fine.gif", "m_onma")),
        Rule(listOf("oi doi oi", "shock", "giat minh", "soc", "bat ngo", "mindblown", "wow", "omg"), listOf("gif_meme_mindblown.gif", "m_oidoioi")),
        Rule(listOf("cuu", "cuu tui", "help", "sos", "hoang", "panic", "chet roi"), listOf("gif_meme_panic.gif", "m_cuutui")),
        Rule(listOf("loading", "tai nao", "lag", "treo", "load", "khong hieu"), listOf("gif_meme_loading.gif", "m_loading")),
        Rule(listOf("chay tui", "het tien", "broke", "ngheo", "luong", "vi rong", "mac no"), listOf("gif_meme_broke.gif", "m_chaytui")),
        Rule(listOf("xin via", "xinvia", "cau may", "may man", "pray", "nan ni"), listOf("gif_meme_xinvia.gif", "m_xinvia")),
        Rule(listOf("dinh", "qua dinh", "fire", "xuat sac", "sieu dinh", "10 diem"), listOf("gif_meme_fire.gif", "m_quadinh")),
        Rule(listOf("sus", "dang ngo", "nghi ngo", "nghi", "tham tu", "soi"), listOf("gif_meme_sus.gif", "m_sus")),
        Rule(listOf("cuoi deu", "smirk", "hehe", "hihi", "deu", "nham hiem"), listOf("gif_meme_smirk.gif", "m_cuoideu")),
        Rule(listOf("bat luc", "bo tay", "facepalm", "chan", "het loi"), listOf("gif_meme_batluc.gif", "m_batluc")),
        Rule(listOf("het cuu", "toi roi", "xong doi", "toang"), listOf("m_hetcuu", "gif_meme_facepalm.gif")),
        Rule(listOf("li xi", "lixi", "tet", "phong bao", "tien", "mung tuoi"), listOf("gif_meme_lixi.gif", "m_lixi")),
        Rule(listOf("deadline", "ot", "tang ca", "bao cao", "viec nhieu"), listOf("m_deadline", "gif_meme_panic.gif")),
        Rule(listOf("ra de", "flex", "khoe", "chanh"), listOf("m_raden", "gif_meme_dealwithit.gif")),
        Rule(listOf("tin hieu", "ra tin hieu", "tha thinh"), listOf("m_tinhieu", "thathinh")),
        Rule(listOf("the a", "that a", "u la troi", "thiet khong", "really"), listOf("m_thea", "gif_meme_sus.gif")),
        Rule(listOf("slay", "xin so", "quyen ru", "dep xuat sac"), listOf("m_slay", "gif_meme_fire.gif")),
        Rule(listOf("khoan", "khoan da", "wait", "dung lai", "tu tu"), listOf("m_wait", "gif_meme_stare.gif")),
        Rule(listOf("chuan", "chuan luon", "dung roi", "agree", "100"), listOf("m_agree", "gif_daily_ok.gif")),
        // Love & Affection
        Rule(listOf("om", "om chat", "hug", "cuddle"), listOf("gif_love_hug.gif", "om")),
        Rule(listOf("hon", "hon gio", "hon ma", "kiss", "moah", "chut"), listOf("gif_love_kiss.gif", "honma")),
        Rule(listOf("nho", "nho em", "nho anh", "nho ban", "miss"), listOf("gif_love_miss.gif", "nho")),
        Rule(listOf("yeu", "iu", "love", "tim", "tha tim", "heart"), listOf("gif_love_heart.gif", "yeu")),
        Rule(listOf("thuong", "ngai", "shy", "blush", "xau ho"), listOf("gif_love_shy.gif", "ngai")),
        Rule(listOf("hoa", "tang hoa", "bouquet", "flower"), listOf("gif_love_bouquet.gif", "tanghoa")),
        Rule(listOf("thu tinh", "letter", "viet thu"), listOf("gif_love_letter.gif", "thutinh")),
        Rule(listOf("xoa dau", "pat", "ngoan"), listOf("gif_love_pat.gif", "xoadau")),
        Rule(listOf("dap chan", "lanh", "cozy", "ngu chung"), listOf("gif_love_cuddle.gif", "dapchan")),
        Rule(listOf("tang qua", "qua", "gift", "sinh nhat"), listOf("tangqua", "gif_love_bouquet.gif")),
        Rule(listOf("xin loi", "sorry", "loi em", "loi anh"), listOf("xinloi", "gif_love_shy.gif")),
        Rule(listOf("doi", "gian", "hmph", "pout", "dỗi"), listOf("gif_daily_angry.gif", "doi")),
        Rule(listOf("gato", "ghen", "jealous"), listOf("gato", "gif_meme_sideeye.gif")),
        Rule(listOf("cho em", "cho anh", "doi ty", "doi chut"), listOf("choem", "gif_daily_run.gif")),
        // Everyday & Mood
        Rule(listOf("ngu ngon", "goodnight", "good night", "di ngu", "ngu", "zzz", "gn"), listOf("gif_love_goodnight.gif", "ngungon")),
        Rule(listOf("chao sang", "chao", "morning", "hello", "hi", "hey", "xin chao"), listOf("gif_daily_morning.gif", "chao")),
        Rule(listOf("an com", "an", "mi", "ramen", "doi bung", "hungry", "eat"), listOf("gif_daily_eat.gif", "ancom")),
        Rule(listOf("tra sua", "trasua", "boba", "milk tea"), listOf("gif_daily_boba.gif", "trasua")),
        Rule(listOf("ca phe", "cafe", "coffee"), listOf("cafe", "gif_daily_morning.gif")),
        Rule(listOf("di choi", "date", "hen ho"), listOf("gif_daily_date.gif", "gif_love_heart.gif")),
        Rule(listOf("khoc", "huhu", "cry", "sad", "buon"), listOf("gif_daily_cry.gif", "khoc")),
        Rule(listOf("co len", "fighting", "cheer", "try"), listOf("gif_daily_cheer.gif", "colen")),
        Rule(listOf("cuoi", "haha", "cuoi xiu", "lol", "lmao", "funny"), listOf("gif_daily_laugh.gif", "cuoi")),
        Rule(listOf("dang toi", "omw", "chay", "run", "toi ngay"), listOf("gif_daily_run.gif", "chay")),
        Rule(listOf("ok", "oke", "okie", "duoc", "dc", "nhat tri"), listOf("gif_daily_ok.gif", "ok")),
        Rule(listOf("met", "tired", "xiu", "duoi"), listOf("met", "gif_meme_facepalm.gif")),
        Rule(listOf("vui", "happy", "yeay", "tuyet"), listOf("vui", "gif_daily_cheer.gif")),
        Rule(listOf("nghe nhac", "nhac", "music"), listOf("nghenhac")),
        Rule(listOf("mua", "troi mua", "rain", "che mua"), listOf("mua")),
        Rule(listOf("tam biet", "bye", "pp", "goodbye"), listOf("bye", "gif_love_kiss.gif")),
        // Pack: cat_bua
        Rule(listOf("meo", "boss", "hoang thuong", "sen", "quyen luc"), listOf("pk_cat_rich", "pk_cat_wave")),
        Rule(listOf("khinh doi", "nhin gi", "cham cham"), listOf("pk_cat_khinh", "pk_cat_judge")),
        Rule(listOf("het to", "aaa", "het that thanh", "la het"), listOf("pk_cat_scream", "gif_meme_panic.gif")),
        Rule(listOf("xu long", "canh cao", "hiss"), listOf("pk_cat_angry_hiss", "gif_meme_no.gif")),
        Rule(listOf("hup tra", "tra xanh", "drama", "hong drama"), listOf("pk_cat_smug_sip", "gif_meme_sideeye.gif")),
        Rule(listOf("le luoi", "the luoi", "blep", "treu"), listOf("pk_cat_blep", "gif_meme_smirk.gif")),
        Rule(listOf("dop ca", "ca", "fish"), listOf("pk_cat_eat_fish", "pk_cat_nap")),
        Rule(listOf("tron", "chui thung", "nap"), listOf("pk_cat_box")),
        // Pack: office
        Rule(listOf("tang ca", "lam them", "guc phim", "ot"), listOf("pk_off_ot", "pk_off_tired_laptop")),
        Rule(listOf("ve luong", "nhan luong", "co luong", "salary"), listOf("pk_off_salary", "gif_meme_fire.gif")),
        Rule(listOf("sep", "da sep", "ok sep", "sếp"), listOf("pk_off_ok_boss", "gif_daily_ok.gif")),
        Rule(listOf("dang hop", "hop", "meeting"), listOf("pk_off_meeting")),
        Rule(listOf("xin nghi", "nghi phep", "off"), listOf("pk_off_leave")),
        Rule(listOf("xong viec", "xong roi", "done"), listOf("pk_off_done", "gif_daily_cheer.gif")),
        Rule(listOf("cuoi tuan", "thu 6", "thu 7", "cn", "weekend"), listOf("pk_off_weekend", "gif_daily_date.gif")),
        Rule(listOf("thu hai", "thu 2", "monday", "dau tuan"), listOf("pk_off_monday", "pk_off_sleep_desk")),
        // Pack: tet & celebrations
        Rule(listOf("chuc tet", "nam moi", "happy new year", "tet vui"), listOf("pk_tet_chucmung", "pk_tet_phao")),
        Rule(listOf("tien vo", "phat tai", "giau", "giau sang"), listOf("pk_tet_tiendao", "gif_meme_lixi.gif")),
        Rule(listOf("banh chung", "banh tet"), listOf("pk_tet_banhchung", "pk_tet_hoa_dao")),
        Rule(listOf("hoa dao", "hoa mai", "phao hoa", "den long"), listOf("pk_tet_phao", "pk_tet_hoa_dao")),
        Rule(listOf("sinh nhat", "hpbd", "birthday"), listOf("pk_tet_sinh_nhat", "pk_tet_party")),
        Rule(listOf("noel", "giang sinh", "christmas"), listOf("pk_tet_noel")),
        Rule(listOf("quay", "quay len", "party"), listOf("pk_tet_party", "gif_meme_fire.gif")),
        // Pack: couple
        Rule(listOf("nam tay", "hold hand"), listOf("pk_cp_hold_hand", "gif_love_hug.gif")),
        Rule(listOf("xem phim", "movie", "netflix"), listOf("pk_cp_movie")),
        Rule(listOf("ky niem", "anniversary", "anni"), listOf("pk_cp_anniv", "gif_love_bouquet.gif")),
        Rule(listOf("moc ngoeo", "hua", "promise"), listOf("pk_cp_promise")),
        Rule(listOf("cho di choi", "di dao", "don em", "don anh"), listOf("pk_cp_carry", "gif_daily_date.gif")),
        Rule(listOf("mai ben nhau", "ben nhau", "forever"), listOf("pk_cp_forever", "gif_love_heart.gif")),
        Rule(listOf("uong chung", "chung ly"), listOf("pk_cp_couple_tea")),
        // Pack: food
        Rule(listOf("pho", "to pho", "bun"), listOf("pk_fd_pho", "gif_daily_pho.gif")),
        Rule(listOf("banh mi", "bm"), listOf("pk_fd_banhmi")),
        Rule(listOf("lau", "di an lau", "hotpot"), listOf("pk_fd_lau")),
        Rule(listOf("do nuong", "nuong", "bbq"), listOf("pk_fd_nuong")),
        Rule(listOf("ga ran", "ga", "kfc"), listOf("pk_fd_ga_ran")),
        Rule(listOf("pizza"), listOf("pk_fd_pizza")),
        Rule(listOf("kem", "an kem", "ice cream"), listOf("pk_fd_kem")),
        Rule(listOf("cung ly", "nhau", "bia", "cheers"), listOf("pk_fd_nuoc_ngot")),
        Rule(listOf("no cang", "no qua", "an no"), listOf("pk_fd_no_cang")),
        Rule(listOf("them", "them qua", "ngon qua"), listOf("pk_fd_them", "gif_daily_eat.gif")),
        Rule(listOf("tra da", "tra chanh"), listOf("pk_fd_tra_da")),
        // Pack: meme_cn (Chinese Biaoqing / Panda-head)
        Rule(listOf("biaoqing", "bua tq", "meme tq", "gau truc", "panda"), listOf("pk_mcn_smug", "gif_meme_troll.gif")),
        Rule(listOf("troll", "cuoi xiu tq"), listOf("gif_meme_troll.gif", "gif_meme_crylaugh.gif")),
        Rule(listOf("can loi", "speechless", "het noi"), listOf("pk_mcn_speechless", "pk_mhum_facepalm")),
        Rule(listOf("tuc dien", "gian lam", "cay", "cay cu"), listOf("pk_mcn_rage", "gif_meme_rage.gif")),
        Rule(listOf("bay hon", "xuat hon", "chong mat"), listOf("pk_mcn_soul", "gif_meme_soul.gif")),
        Rule(listOf("gi co", "cai gi", "gi vay"), listOf("pk_mcn_shock", "pk_mdog_judge")),
        Rule(listOf("dinh noc", "kich tran", "bay phap phoi"), listOf("pk_mcn_boss", "pk_mhum_cheer")),
        Rule(listOf("tuyet voi", "xuat sac", "10 diem"), listOf("pk_mcn_thumb")),
        Rule(listOf("xin day", "van xin", "nan ni"), listOf("pk_mcn_beg", "pk_mhum_pray")),
        Rule(listOf("ngai ghe", "ngai lam"), listOf("pk_mcn_awkward")),
        // Pack: meme_cat
        Rule(listOf("ha", "huh", "chua hieu"), listOf("pk_mcat_huh", "gif_meme_huh.gif")),
        Rule(listOf("cai nhau", "choang", "chui"), listOf("pk_mcat_yell")),
        Rule(listOf("pop cat", "popcat", "o mom"), listOf("pk_mcat_pop", "gif_meme_popcat.gif")),
        Rule(listOf("da vang", "vang a"), listOf("pk_mcat_polite")),
        Rule(listOf("dap ban", "tuc qua"), listOf("pk_mcat_slam")),
        Rule(listOf("o banh", "beo", "map"), listOf("pk_mcat_loaf")),
        Rule(listOf("me qua", "ngat xiu", "cuti"), listOf("pk_mcat_melt")),
        // Pack: meme_dog
        Rule(listOf("cho", "doge", "shiba", "corgi", "husky", "cheems"), listOf("pk_mdog_buff", "gif_meme_cheems.gif")),
        Rule(listOf("ngau loi", "chat choi", "ngau"), listOf("pk_mdog_cool", "pk_mhum_cool")),
        Rule(listOf("ngao", "ngo", "derp"), listOf("pk_mdog_derp")),
        Rule(listOf("manh me", "co bap", "buff"), listOf("pk_mdog_buff", "gif_meme_buff.gif")),
        Rule(listOf("ngoan lam", "ngoan"), listOf("pk_mdog_polite")),
        Rule(listOf("aooo", "hu"), listOf("pk_mdog_howl")),
        Rule(listOf("nghi lam", "khong tin"), listOf("pk_mdog_sideeye")),
        Rule(listOf("on ap"), listOf("pk_mdog_fine")),
        // Pack: meme_bear
        Rule(listOf("capybara", "capy", "chill", "thu gian"), listOf("pk_mbear_capy", "gif_meme_capy.gif")),
        Rule(listOf("gau", "tram cam", "sad"), listOf("pk_mbear_depress", "pk_mbear_cry")),
        Rule(listOf("dai gia", "rich", "giau co"), listOf("pk_mbear_rich")),
        Rule(listOf("du roi", "thoi di", "met moi"), listOf("pk_mbear_angry")),
        Rule(listOf("hong drama", "uong tra", "hong"), listOf("pk_mbear_tea", "gif_meme_drama.gif")),
        Rule(listOf("biet het", "hieu het"), listOf("pk_mbear_smirk")),
        Rule(listOf("ui cha", "oi troi"), listOf("pk_mbear_shock")),
        Rule(listOf("ngu tiep", "buon ngu"), listOf("pk_mbear_sleep")),
        // Pack: meme_human
        Rule(listOf("no nao", "hack nao", "lu"), listOf("pk_mhum_mindblown", "gif_meme_mind.gif")),
        Rule(listOf("bo tay", "chiu luon", "chiu"), listOf("pk_mhum_facepalm")),
        Rule(listOf("toang", "toang roi", "chet chac"), listOf("pk_mhum_sweat")),
        Rule(listOf("quy lay", "lay luon", "tha em"), listOf("pk_mhum_pray")),
        Rule(listOf("soc qua", "qua soc"), listOf("pk_mhum_shock")),
        Rule(listOf("liec nhe"), listOf("pk_mhum_sideeye"))
    )

    private val KEYWORD_TO_IDS: Map<String, List<String>> = buildMap {
        for (rule in RULES) {
            for (kw in rule.keywords) {
                val folded = TypoCorrector.foldVietnamese(kw).trim()
                if (folded.isNotEmpty()) {
                    put(folded, rule.itemIds)
                }
            }
        }
    }

    /**
     * Suggests up to [limit] media item IDs (stickers or animated GIFs) matching
     * the currently typed word or recent trailing phrase (1–3 words).
     */
    fun suggestIds(composingWord: String, recentTextBeforeCursor: String = "", limit: Int = 2): List<String> {
        if (limit <= 0) return emptyList()
        val results = LinkedHashSet<String>()

        fun addIds(ids: List<String>?) {
            if (ids == null) return
            for (id in ids) {
                results.add(id)
                if (results.size >= limit) return
            }
        }

        val combined = buildString {
            if (recentTextBeforeCursor.isNotBlank()) {
                append(recentTextBeforeCursor.trim())
            }
            if (composingWord.isNotBlank()) {
                if (isNotEmpty() && !recentTextBeforeCursor.endsWith(composingWord)) {
                    append(' ')
                }
                if (!recentTextBeforeCursor.trimEnd().endsWith(composingWord)) {
                    append(composingWord.trim())
                }
            }
        }

        val tokens = combined
            .split(Regex("[\\s,.!?;:()\"']+"))
            .map { TypoCorrector.foldVietnamese(it).trim() }
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) return emptyList()

        // Try longest trailing phrase first (3 words -> 2 words -> 1 word)
        for (span in 3 downTo 1) {
            if (tokens.size >= span) {
                val phrase = tokens.subList(tokens.size - span, tokens.size).joinToString(" ")
                addIds(KEYWORD_TO_IDS[phrase])
                if (results.size >= limit) return results.toList()
            }
        }

        // Also match current composing word directly (even before pressing Space!)
        val compFolded = TypoCorrector.foldVietnamese(composingWord).trim()
        if (compFolded.length >= 2) {
            addIds(KEYWORD_TO_IDS[compFolded])
        }

        return results.toList()
    }

    /**
     * Resolves suggested IDs against the currently loaded sticker + GIF pools.
     */
    fun suggestItems(
        composingWord: String,
        recentTextBeforeCursor: String,
        stickers: List<MediaItem>,
        gifs: List<MediaItem>,
        limit: Int = 2
    ): List<MediaItem> {
        val ids = suggestIds(composingWord, recentTextBeforeCursor, limit)
        if (ids.isEmpty()) return emptyList()
        val byId = HashMap<String, MediaItem>(stickers.size + gifs.size)
        for (s in stickers) byId[s.id] = s
        for (g in gifs) byId[g.id] = g
        return ids.mapNotNull { byId[it] }
    }
}
