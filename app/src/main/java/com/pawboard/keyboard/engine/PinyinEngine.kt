package com.pawboard.keyboard.engine

/**
 * Lightweight offline Pinyin -> Hanzi / phrase composer.
 * Supports:
 *  - Full Pinyin exact & prefix matching ("nihao" -> "你好", "ni" -> "你", "nih" -> "你好")
 *  - Jianpin / abbreviated Pinyin ("nh" -> "你好", "xx" -> "谢谢", "dbq" -> "对不起", "wsm" -> "为什么")
 *  - Hybrid partial Pinyin ("nhao" -> "你好", "ni'h" -> "你好", "xi'an" -> "西安")
 *  - Multi-syllable greedy segmentation fallback
 */
class PinyinEngine {
    private val buffer = StringBuilder()
    private var lastCommitted: String = ""

    data class CandidateItem(
        val text: String,
        val consumedLen: Int
    )

    data class ExternalEntry(
        val full: String,
        val jianpin: String,
        val hanzi: String
    )

    val composingText: String
        get() = buffer.toString()

    val isComposing: Boolean
        get() = buffer.isNotEmpty()

    fun reset() {
        buffer.clear()
        lastCommitted = ""
    }

    fun backspace(): Boolean {
        if (buffer.isEmpty()) return false
        buffer.deleteCharAt(buffer.length - 1)
        return true
    }

    fun processChar(ch: Char): String {
        buffer.append(ch.lowercaseChar())
        return buffer.toString()
    }

    /**
     * Selects a candidate and consumes only the prefix it matches (Gboard incremental 逐字选词).
     * Example: buffer = "nh", user picks "你" (len=1) -> commits "你", keeps "h" composing!
     */
    fun selectCandidate(candidate: String): Pair<String, Boolean> {
        val consume = candidateItems()
            .firstOrNull { it.text == candidate }
            ?.consumedLen
            ?.coerceIn(0, buffer.length)
            ?: buffer.length
        if (consume >= buffer.length) {
            buffer.clear()
        } else {
            buffer.delete(0, consume)
            while (buffer.isNotEmpty() && buffer[0] == '\'') {
                buffer.deleteCharAt(0)
            }
        }
        lastCommitted = candidate
        return candidate to buffer.isNotEmpty()
    }

    fun nextWordSuggestions(): List<String> {
        if (lastCommitted.isEmpty()) return emptyList()
        return NEXT_WORD_MAP[lastCommitted]
            ?: NEXT_WORD_MAP[lastCommitted.takeLast(1)]
            ?: emptyList()
    }

    fun candidates(): List<String> = candidateItems().map { it.text }

    fun candidateItems(): List<CandidateItem> {
        val raw = buffer.toString().lowercase()
        if (raw.isEmpty()) return emptyList()
        val clean = raw.replace("'", "")
        if (clean.isEmpty()) return listOf(CandidateItem(raw, raw.length))

        val ranked = linkedMapOf<String, Int>()
        fun add(text: String, consumed: Int) {
            if (text.isEmpty() || ranked.containsKey(text)) return
            ranked[text] = consumed.coerceIn(1, raw.length)
        }

        // 1. Exact full Pinyin phrase match (e.g., "nihao" -> "你好")
        PHRASE_DICT[clean]?.forEach { add(it, raw.length) }

        // 1b. External CC-CEDICT full Pinyin exact matches (12,500+ ranked words!)
        extFullMap[clean]?.take(6)?.forEach { add(it, raw.length) }

        // 2. Exact Jianpin / abbreviated Pinyin phrase match (e.g., "nh" -> "你好", "xx" -> "谢谢")
        JIANPIN_DICT[clean]?.forEach { add(it, raw.length) }
        extJianpinMap[clean]?.take(6)?.forEach { add(it, raw.length) }

        // 3. Exact single syllable match (e.g., "ni" -> "你")
        SYLLABLE_DICT[clean]?.forEach { add(it, raw.length) }

        // 4. Multi-syllable segmentation (handles apostrophes like "xi'an" and full strings)
        val segmented = if (raw.contains('\'')) {
            segmentExplicit(raw)
        } else {
            segmentToHanzi(clean)
        }
        if (segmented != null) {
            add(segmented, raw.length)
        }

        // 5. Hybrid partial/initial phrase matching (e.g., "nhao" -> "你好", "ni'h" -> "你好")
        if (clean.length >= 2 && ranked.size < 10) {
            val parts = if (raw.contains('\'')) raw.split('\'').filter { it.isNotEmpty() } else null
            for (entry in PHRASE_ENTRIES) {
                if (ranked.size >= 10) break
                val matched = if (parts != null) {
                    matchesSyllablePrefixes(parts, entry.syllables)
                } else {
                    entry.full.startsWith(clean) ||
                        (entry.full != clean && matchesHybrid(clean, 0, entry.syllables, 0))
                }
                if (matched) {
                    entry.hanzi.firstOrNull()?.let { add(it, raw.length) }
                }
            }
        }

        // 6. Jianpin prefix matches (e.g., "nh" also shows "你好吗", "wx" shows "我想你")
        if (clean.length >= 2 && ranked.size < 11) {
            for (entry in PHRASE_ENTRIES) {
                if (ranked.size >= 11) break
                if (entry.jianpin.startsWith(clean) && entry.jianpin != clean) {
                    entry.hanzi.firstOrNull()?.let { add(it, raw.length) }
                }
            }
        }

        // 7. Leading single-syllable & initial-letter candidates so user can pick 1 char at a time!
        if (raw.length >= 2 && !raw.startsWith('\'')) {
            val maxLead = minOf(6, raw.length - 1)
            for (len in maxLead downTo 1) {
                val lead = raw.substring(0, len)
                if (lead.contains('\'')) continue
                SYLLABLE_DICT[lead]?.take(4)?.forEach { add(it, len) }
            }
        }
        INITIAL_CHARS[raw[0]]?.forEach { ch ->
            if (ranked.size < 14) {
                add(ch, 1)
            }
        }

        // 8. Prefix matches for single syllables & external CC-CEDICT words
        if (ranked.size < 14) {
            extFullMap.entries
                .asSequence()
                .filter { it.key.startsWith(clean) && it.key != clean }
                .take(4)
                .forEach { entry -> entry.value.firstOrNull()?.let { add(it, raw.length) } }
        }
        if (ranked.size < 14) {
            SYLLABLE_DICT.entries
                .filter { it.key.startsWith(clean) && it.key != clean }
                .take(6)
                .forEach { entry -> entry.value.firstOrNull()?.let { add(it, raw.length) } }
        }

        // 9. Always keep raw text selectable as fallback if nothing matched
        if (ranked.isEmpty()) {
            add(raw, raw.length)
        }
        return ranked.entries.take(14).map { CandidateItem(it.key, it.value) }
    }

    private fun segmentExplicit(raw: String): String? {
        val parts = raw.split('\'').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val sb = StringBuilder()
        for (p in parts) {
            val cand = PHRASE_DICT[p]?.firstOrNull() ?: SYLLABLE_DICT[p]?.firstOrNull() ?: return null
            sb.append(cand)
        }
        return sb.toString()
    }

    private fun matchesSyllablePrefixes(parts: List<String>, syllables: List<String>): Boolean {
        if (parts.size > syllables.size) return false
        for (i in parts.indices) {
            if (!syllables[i].startsWith(parts[i])) return false
        }
        return true
    }

    /**
     * Checks if [input] from [pos] matches [syllables] from [sylIdx] where each syllable
     * can be typed either as its initial letter (Jianpin) or any non-empty prefix/full syllable.
     */
    private fun matchesHybrid(input: String, pos: Int, syllables: List<String>, sylIdx: Int): Boolean {
        if (pos == input.length) return sylIdx >= 2 && sylIdx == syllables.size
        if (sylIdx >= syllables.size) return false
        val syl = syllables[sylIdx]
        val maxLen = minOf(syl.length, input.length - pos)
        for (len in maxLen downTo 1) {
            if (syl.startsWith(input.substring(pos, pos + len))) {
                if (matchesHybrid(input, pos + len, syllables, sylIdx + 1)) return true
            }
        }
        return false
    }

    private fun segmentToHanzi(raw: String): String? {
        if (raw.length < 2) return null
        val sb = StringBuilder()
        var idx = 0
        var count = 0
        while (idx < raw.length) {
            var matched: String? = null
            var matchedLen = 0
            for (len in minOf(6, raw.length - idx) downTo 1) {
                val sub = raw.substring(idx, idx + len)
                val cand = PHRASE_DICT[sub]?.firstOrNull() ?: SYLLABLE_DICT[sub]?.firstOrNull()
                if (cand != null) {
                    matched = cand
                    matchedLen = len
                    break
                }
            }
            if (matched == null) return null
            sb.append(matched)
            idx += matchedLen
            count++
        }
        return if (count >= 2) sb.toString() else null
    }

    private data class PhraseEntry(
        val syllables: List<String>,
        val full: String,
        val jianpin: String,
        val hanzi: List<String>
    )

    companion object {
        @Volatile
        private var extFullMap: Map<String, List<String>> = emptyMap()
        @Volatile
        private var extJianpinMap: Map<String, List<String>> = emptyMap()

        fun installExternalDict(entries: List<ExternalEntry>) {
            val full = LinkedHashMap<String, MutableList<String>>(entries.size)
            val jp = LinkedHashMap<String, MutableList<String>>(entries.size / 2)
            for (e in entries) {
                val fList = full.getOrPut(e.full) { mutableListOf() }
                if (fList.size < 8 && !fList.contains(e.hanzi)) fList.add(e.hanzi)
                if (e.jianpin.length >= 2) {
                    val jList = jp.getOrPut(e.jianpin) { mutableListOf() }
                    if (jList.size < 8 && !jList.contains(e.hanzi)) jList.add(e.hanzi)
                }
            }
            extFullMap = full
            extJianpinMap = jp
        }

        fun externalDictSize(): Int = extFullMap.values.sumOf { it.size }

        private fun p(syllables: String, vararg hanzi: String): PhraseEntry {
            val parts = syllables.split(' ')
            val full = parts.joinToString("")
            val jianpin = parts.joinToString("") { it.first().toString() }
            return PhraseEntry(parts, full, jianpin, hanzi.toList())
        }

        private val PHRASE_ENTRIES: List<PhraseEntry> = listOf(
            // Greetings & everyday chat
            p("ni hao", "你好", "拟好"),
            p("ni hao ma", "你好吗"),
            p("xie xie", "谢谢"),
            p("xie xie ni", "谢谢你"),
            p("bu ke qi", "不客气"),
            p("dui bu qi", "对不起"),
            p("mei guan xi", "没关系"),
            p("mei shi", "没事"),
            p("zai jian", "再见"),
            p("bai bai", "拜拜"),
            p("zao shang hao", "早上好"),
            p("wan shang hao", "晚上好"),
            p("xia wu hao", "下午好"),
            p("wan an", "晚安"),
            p("hao jiu bu jian", "好久不见"),
            p("huan ying", "欢迎"),
            p("gong xi", "恭喜"),
            p("sheng ri kuai le", "生日快乐"),
            p("xin nian kuai le", "新年快乐"),
            // Love & feelings
            p("wo ai ni", "我爱你"),
            p("wo xiang ni", "我想你"),
            p("xi huan", "喜欢"),
            p("xi huan ni", "喜欢你"),
            p("kai xin", "开心"),
            p("gao xing", "高兴"),
            p("ke ai", "可爱"),
            p("bao bao", "抱抱", "宝宝"),
            p("qin qin", "亲亲"),
            p("xin ku le", "辛苦了"),
            p("xiang ni", "想你"),
            p("ai ni", "爱你"),
            // Pronouns & people
            p("wo men", "我们"),
            p("ni men", "你们"),
            p("ta men", "他们"),
            p("da jia", "大家"),
            p("peng you", "朋友"),
            p("jia ren", "家人"),
            p("lao shi", "老师"),
            p("tong xue", "同学"),
            p("ba ba", "爸爸"),
            p("ma ma", "妈妈"),
            p("ge ge", "哥哥"),
            p("jie jie", "姐姐"),
            p("di di", "弟弟"),
            p("mei mei", "妹妹"),
            p("nan peng you", "男朋友"),
            p("nv peng you", "女朋友"),
            // Common questions & replies
            p("hao de", "好的"),
            p("hao le", "好了"),
            p("bu hao", "不好"),
            p("ke yi", "可以"),
            p("bu ke yi", "不可以"),
            p("xing ba", "行吧"),
            p("wei shen me", "为什么"),
            p("zen me", "怎么"),
            p("zen me le", "怎么了"),
            p("zen me yang", "怎么样"),
            p("zhen de", "真的"),
            p("zhen de ma", "真的吗"),
            p("shen me", "什么"),
            p("gan ma", "干嘛"),
            p("mei you", "没有"),
            p("zhi dao", "知道"),
            p("bu zhi dao", "不知道"),
            p("ming bai", "明白"),
            p("que ding", "确定"),
            p("dang ran", "当然"),
            p("ying gai", "应该"),
            p("kuai dian", "快点"),
            p("kuai lai", "快来"),
            p("deng yi xia", "等一下"),
            p("yi hui er", "一会儿"),
            p("bu cuo", "不错"),
            p("tai hao le", "太好了"),
            p("suan le", "算了"),
            p("mei wen ti", "没问题"),
            p("wen ti", "问题"),
            p("zhu yi", "注意"),
            p("xiao xin", "小心"),
            p("jia you", "加油"),
            p("hen hao", "很好"),
            p("fa xiao xi", "发消息"),
            // Time
            p("jin tian", "今天"),
            p("ming tian", "明天"),
            p("zuo tian", "昨天"),
            p("xian zai", "现在"),
            p("shi jian", "时间"),
            p("ma shang", "马上"),
            p("gang cai", "刚才"),
            p("yi hou", "以后"),
            p("yi qian", "以前"),
            p("zao dian", "早点"),
            p("wan dian", "晚点"),
            p("mei tian", "每天"),
            p("zhou mo", "周末"),
            // Daily life
            p("chi fan", "吃饭"),
            p("chi fan le ma", "吃饭了吗"),
            p("he shui", "喝水"),
            p("shui jiao", "睡觉"),
            p("qi chuang", "起床"),
            p("shang ban", "上班"),
            p("xia ban", "下班"),
            p("shang ke", "上课"),
            p("xia ke", "下课"),
            p("hui jia", "回家"),
            p("chu qu", "出去"),
            p("chu lai", "出来"),
            p("mai dong xi", "买东西"),
            p("kan dian ying", "看电影"),
            p("ting yin yue", "听音乐"),
            p("da dian hua", "打电话"),
            p("na li", "哪里"),
            p("zhe li", "这里"),
            p("na er", "那儿"),
            p("nai cha", "奶茶"),
            p("ka fei", "咖啡"),
            p("shou ji", "手机"),
            p("dian nao", "电脑"),
            p("zhao pian", "照片"),
            p("jie tu", "截图"),
            p("geng xin", "更新"),
            p("xiao mao", "小猫", "🐱"),
            p("xiao gou", "小狗", "🐶"),
            // Languages & places
            p("zhong guo", "中国"),
            p("zhong wen", "中文"),
            p("yue nan", "越南"),
            p("yue nan yu", "越南语"),
            p("ying wen", "英文"),
            p("ri yu", "日语"),
            p("han yu", "韩语"),
            p("xi an", "西安"),
            p("bei jing", "北京"),
            p("shang hai", "上海"),
            p("ha nei", "河内"),
            p("ha ha", "哈哈", "哈哈哈"),
            p("he he", "呵呵"),
            p("xi xi", "嘻嘻")
        )

        private val PHRASE_DICT: Map<String, List<String>> = buildMap<String, MutableList<String>> {
            for (e in PHRASE_ENTRIES) {
                getOrPut(e.full) { mutableListOf() }.addAll(e.hanzi)
            }
        }

        private val JIANPIN_DICT: Map<String, List<String>> = buildMap<String, MutableList<String>> {
            for (e in PHRASE_ENTRIES) {
                getOrPut(e.jianpin) { mutableListOf() }.addAll(e.hanzi.take(1))
            }
        }

        private val INITIAL_CHARS: Map<Char, List<String>> = mapOf(
            'a' to listOf("啊", "爱", "安", "阿"),
            'b' to listOf("不", "吧", "把", "别", "白", "包"),
            'c' to listOf("吃", "出", "从", "错", "才", "长"),
            'd' to listOf("的", "大", "到", "都", "对", "打"),
            'e' to listOf("饿", "二", "而", "儿"),
            'f' to listOf("发", "饭", "放", "飞", "分", "风"),
            'g' to listOf("个", "给", "过", "高", "跟", "刚"),
            'h' to listOf("好", "和", "很", "会", "回", "还", "喝"),
            'j' to listOf("就", "今", "叫", "觉", "家", "见"),
            'k' to listOf("可", "看", "快", "开", "口", "哭"),
            'l' to listOf("了", "来", "里", "老", "累", "冷"),
            'm' to listOf("没", "吗", "我", "明", "猫", "买", "忙"),
            'n' to listOf("你", "那", "能", "年", "难", "男", "女"),
            'o' to listOf("哦", "喔", "偶"),
            'p' to listOf("怕", "朋", "跑", "拍", "平"),
            'q' to listOf("去", "请", "起", "气", "前", "钱"),
            'r' to listOf("人", "让", "热", "然", "日", "肉"),
            's' to listOf("是", "说", "什", "时", "上", "少", "睡"),
            't' to listOf("他", "她", "太", "天", "听", "同"),
            'w' to listOf("我", "为", "晚", "玩", "问", "无"),
            'x' to listOf("想", "小", "下", "现", "笑", "喜", "谢"),
            'y' to listOf("有", "一", "要", "也", "以", "用", "因"),
            'z' to listOf("在", "这", "真", "知", "中", "走", "做")
        )

        private val NEXT_WORD_MAP: Map<String, List<String>> = mapOf(
            "你" to listOf("好", "们", "呢", "在", "的", "要", "想", "去", "吗"),
            "我" to listOf("也", "想", "爱", "在", "们", "不", "很", "要", "去"),
            "他" to listOf("们", "说", "在", "不", "很", "也", "要"),
            "她" to listOf("说", "在", "很", "也", "好", "真"),
            "好" to listOf("的", "吗", "呀", "啊", "吧", "久", "吃", "看"),
            "今" to listOf("天", "晚", "年"),
            "明" to listOf("天", "白", "年"),
            "昨" to listOf("天", "晚"),
            "谢" to listOf("谢", "你"),
            "对" to listOf("不", "啊", "呀", "的"),
            "没" to listOf("有", "关", "事", "问"),
            "不" to listOf("客", "是", "要", "知", "好", "错", "会"),
            "很" to listOf("好", "开心", "可爱", "想"),
            "吃" to listOf("饭", "了", "吗", "啥"),
            "睡" to listOf("觉", "了", "吧", "好"),
            "在" to listOf("吗", "家", "这", "那", "哪"),
            "喜" to listOf("欢"),
            "爱" to listOf("你"),
            "想" to listOf("你", "去", "吃", "睡"),
            "中" to listOf("国", "文"),
            "越" to listOf("南")
        )

        private val SYLLABLE_DICT: Map<String, List<String>> = mapOf(
            "a" to listOf("啊", "阿", "呀"),
            "ai" to listOf("爱", "哎", "矮"),
            "an" to listOf("安", "按", "暗"),
            "ba" to listOf("吧", "把", "八", "爸", "巴", "罢"),
            "bai" to listOf("白", "百", "拜"),
            "ban" to listOf("班", "半", "办", "版"),
            "bang" to listOf("帮", "棒", "绑"),
            "bao" to listOf("包", "报", "宝", "抱"),
            "bei" to listOf("被", "北", "杯", "备"),
            "ben" to listOf("本", "笨"),
            "bi" to listOf("比", "笔", "必", "闭"),
            "bian" to listOf("边", "变", "便", "编"),
            "bie" to listOf("别"),
            "bu" to listOf("不", "部", "步", "布"),
            "cai" to listOf("才", "菜", "猜"),
            "can" to listOf("餐", "参"),
            "cao" to listOf("草", "操"),
            "cha" to listOf("茶", "查", "差"),
            "chan" to listOf("产", "长"),
            "chang" to listOf("长", "常", "唱", "场"),
            "chao" to listOf("超", "吵", "炒"),
            "che" to listOf("车", "撤"),
            "chen" to listOf("陈", "沉"),
            "cheng" to listOf("成", "城", "程"),
            "chi" to listOf("吃", "迟", "尺"),
            "chong" to listOf("虫", "重", "冲"),
            "chu" to listOf("出", "初", "除"),
            "chuan" to listOf("穿", "船", "传"),
            "chuang" to listOf("床", "窗"),
            "ci" to listOf("次", "词", "此"),
            "cong" to listOf("从", "聪"),
            "cuo" to listOf("错", "措"),
            "da" to listOf("大", "打", "答", "达"),
            "dai" to listOf("带", "待", "代"),
            "dan" to listOf("但", "单", "蛋"),
            "dang" to listOf("当", "党", "档"),
            "dao" to listOf("到", "道", "刀", "倒"),
            "de" to listOf("的", "得", "地"),
            "deng" to listOf("等", "灯", "登"),
            "di" to listOf("地", "第", "低", "底", "弟"),
            "dian" to listOf("点", "电", "店"),
            "diao" to listOf("掉", "调"),
            "ding" to listOf("定", "顶", "订"),
            "dong" to listOf("东", "动", "懂", "冬"),
            "dou" to listOf("都", "豆", "斗"),
            "du" to listOf("读", "度", "都", "肚"),
            "duan" to listOf("短", "段", "断"),
            "dui" to listOf("对", "队"),
            "duo" to listOf("多", "朵", "躲"),
            "e" to listOf("饿", "恶", "额"),
            "er" to listOf("二", "而", "儿", "耳"),
            "fa" to listOf("发", "法", "罚"),
            "fan" to listOf("饭", "反", "烦", "翻"),
            "fang" to listOf("放", "房", "方", "防"),
            "fei" to listOf("非", "飞", "费", "肥"),
            "fen" to listOf("分", "粉", "份"),
            "feng" to listOf("风", "封", "峰"),
            "fu" to listOf("服", "付", "父", "福"),
            "gai" to listOf("该", "改", "盖"),
            "gan" to listOf("感", "敢", "干"),
            "gang" to listOf("刚", "港", "钢"),
            "gao" to listOf("高", "告", "搞"),
            "ge" to listOf("个", "歌", "哥", "给"),
            "gei" to listOf("给"),
            "gen" to listOf("跟", "根"),
            "geng" to listOf("更"),
            "gong" to listOf("工", "公", "共"),
            "gou" to listOf("狗", "够", "购"),
            "gu" to listOf("古", "故", "固"),
            "gua" to listOf("瓜", "挂"),
            "guai" to listOf("怪", "乖"),
            "guan" to listOf("关", "管", "馆"),
            "guang" to listOf("光", "广"),
            "gui" to listOf("贵", "鬼", "归"),
            "guo" to listOf("过", "国", "果"),
            "ha" to listOf("哈", "蛤"),
            "hai" to listOf("还", "海", "害"),
            "han" to listOf("汉", "韩", "汗", "喊"),
            "hao" to listOf("好", "号", "耗"),
            "he" to listOf("和", "喝", "合", "河"),
            "hei" to listOf("黑", "嘿"),
            "hen" to listOf("很", "恨"),
            "hong" to listOf("红", "宏", "哄"),
            "hou" to listOf("后", "候", "厚"),
            "hu" to listOf("湖", "虎", "护", "呼"),
            "hua" to listOf("花", "话", "画", "化"),
            "huai" to listOf("坏", "怀"),
            "huan" to listOf("换", "欢", "还"),
            "huang" to listOf("黄", "慌"),
            "hui" to listOf("会", "回", "灰", "汇"),
            "hun" to listOf("婚", "混"),
            "huo" to listOf("火", "活", "或", "货"),
            "ji" to listOf("几", "机", "记", "急", "极"),
            "jia" to listOf("家", "加", "假", "价"),
            "jian" to listOf("见", "间", "件", "简"),
            "jiang" to listOf("讲", "将", "奖"),
            "jiao" to listOf("叫", "教", "觉", "脚"),
            "jie" to listOf("接", "姐", "结", "借"),
            "jin" to listOf("今", "进", "近", "金"),
            "jing" to listOf("经", "精", "静", "景"),
            "jiu" to listOf("就", "九", "久", "酒"),
            "ju" to listOf("句", "举", "局", "拒"),
            "jue" to listOf("觉", "决", "绝"),
            "kai" to listOf("开", "凯"),
            "kan" to listOf("看", "砍"),
            "kao" to listOf("考", "靠", "烤"),
            "ke" to listOf("可", "课", "客", "渴"),
            "ken" to listOf("肯"),
            "kong" to listOf("空", "控"),
            "kou" to listOf("口", "扣"),
            "ku" to listOf("哭", "苦", "库"),
            "kuai" to listOf("快", "块"),
            "kuan" to listOf("宽", "款"),
            "kun" to listOf("困"),
            "kuo" to listOf("扩"),
            "la" to listOf("啦", "拉", "辣"),
            "lai" to listOf("来"),
            "lan" to listOf("蓝", "懒", "烂"),
            "lang" to listOf("狼", "浪"),
            "lao" to listOf("老", "劳", "捞"),
            "le" to listOf("了", "乐"),
            "lei" to listOf("累", "泪", "类"),
            "leng" to listOf("冷"),
            "li" to listOf("里", "力", "理", "立", "礼"),
            "lian" to listOf("脸", "连", "练", "联"),
            "liang" to listOf("两", "亮", "凉"),
            "liao" to listOf("聊", "料", "疗"),
            "lie" to listOf("列", "烈"),
            "lin" to listOf("林", "临", "邻"),
            "ling" to listOf("零", "灵", "领"),
            "liu" to listOf("六", "留", "流"),
            "long" to listOf("龙", "笼"),
            "lou" to listOf("楼", "漏"),
            "lu" to listOf("路", "录", "绿", "鹿"),
            "luan" to listOf("乱"),
            "lun" to listOf("轮", "论"),
            "luo" to listOf("落", "罗"),
            "ma" to listOf("吗", "妈", "马", "嘛"),
            "mai" to listOf("买", "卖", "麦"),
            "man" to listOf("慢", "满", "漫"),
            "mang" to listOf("忙", "盲"),
            "mao" to listOf("猫", "毛", "帽", "冒"),
            "me" to listOf("么"),
            "mei" to listOf("没", "美", "每", "妹"),
            "men" to listOf("们", "门"),
            "meng" to listOf("梦", "萌", "猛"),
            "mi" to listOf("米", "密", "迷"),
            "mian" to listOf("面", "免", "棉"),
            "miao" to listOf("喵", "秒", "妙"),
            "min" to listOf("民", "敏"),
            "ming" to listOf("明", "名", "命"),
            "mo" to listOf("摸", "魔", "默"),
            "mu" to listOf("木", "目", "母"),
            "na" to listOf("那", "哪", "拿"),
            "nan" to listOf("难", "南", "男"),
            "nao" to listOf("脑", "闹"),
            "ne" to listOf("呢"),
            "nei" to listOf("内"),
            "neng" to listOf("能"),
            "ni" to listOf("你", "泥", "逆"),
            "nian" to listOf("年", "念"),
            "niao" to listOf("鸟", "尿"),
            "nin" to listOf("您"),
            "niu" to listOf("牛", "扭"),
            "nong" to listOf("农", "弄"),
            "nu" to listOf("努", "怒"),
            "nuan" to listOf("暖"),
            "nv" to listOf("女"),
            "o" to listOf("哦", "喔"),
            "ou" to listOf("偶", "欧"),
            "pa" to listOf("怕", "爬"),
            "pai" to listOf("拍", "排", "派"),
            "pan" to listOf("盘", "判"),
            "pang" to listOf("胖", "旁"),
            "pao" to listOf("跑", "泡"),
            "pei" to listOf("陪", "配", "赔"),
            "peng" to listOf("朋", "碰"),
            "pi" to listOf("皮", "屁", "批"),
            "pian" to listOf("片", "偏", "骗"),
            "piao" to listOf("票", "漂"),
            "pin" to listOf("品", "拼"),
            "ping" to listOf("平", "瓶", "评"),
            "po" to listOf("破", "坡"),
            "pu" to listOf("普", "扑"),
            "qi" to listOf("七", "起", "气", "期", "奇"),
            "qian" to listOf("前", "钱", "千", "浅"),
            "qiang" to listOf("强", "墙", "抢"),
            "qiao" to listOf("桥", "敲", "巧"),
            "qie" to listOf("切", "且"),
            "qin" to listOf("亲", "琴", "勤"),
            "qing" to listOf("请", "情", "轻", "清", "晴"),
            "qiong" to listOf("穷"),
            "qiu" to listOf("球", "秋", "求"),
            "qu" to listOf("去", "取", "区", "趣"),
            "quan" to listOf("全", "权", "圈"),
            "que" to listOf("却", "确", "缺"),
            "qun" to listOf("群"),
            "ran" to listOf("然", "染"),
            "rang" to listOf("让"),
            "re" to listOf("热"),
            "ren" to listOf("人", "认", "任"),
            "reng" to listOf("扔", "仍"),
            "ri" to listOf("日"),
            "rong" to listOf("容", "融"),
            "rou" to listOf("肉", "柔"),
            "ru" to listOf("如", "入"),
            "ruan" to listOf("软"),
            "sa" to listOf("洒", "撒"),
            "san" to listOf("三", "散", "伞"),
            "sao" to listOf("扫"),
            "se" to listOf("色"),
            "sha" to listOf("沙", "杀", "傻"),
            "shan" to listOf("山", "善", "闪"),
            "shang" to listOf("上", "商", "伤"),
            "shao" to listOf("少", "烧", "绍"),
            "she" to listOf("蛇", "社", "设"),
            "shen" to listOf("什", "神", "身", "深"),
            "sheng" to listOf("生", "声", "升", "省"),
            "shi" to listOf("是", "时", "十", "事", "使", "师", "市"),
            "shou" to listOf("手", "收", "瘦", "受"),
            "shu" to listOf("书", "数", "树", "熟", "输"),
            "shua" to listOf("刷"),
            "shuai" to listOf("帅", "摔"),
            "shuang" to listOf("双", "爽"),
            "shui" to listOf("水", "谁", "睡"),
            "shuo" to listOf("说"),
            "si" to listOf("四", "死", "思", "私"),
            "song" to listOf("送", "松"),
            "sou" to listOf("搜"),
            "su" to listOf("速", "素", "诉"),
            "suan" to listOf("算", "酸"),
            "sui" to listOf("虽", "岁", "碎"),
            "sun" to listOf("孙"),
            "suo" to listOf("所", "锁"),
            "ta" to listOf("他", "她", "它", "塔"),
            "tai" to listOf("太", "台", "态"),
            "tan" to listOf("谈", "弹", "甜"),
            "tang" to listOf("糖", "汤", "躺"),
            "tao" to listOf("桃", "逃", "套"),
            "te" to listOf("特"),
            "teng" to listOf("疼"),
            "ti" to listOf("提", "体", "题", "踢"),
            "tian" to listOf("天", "甜", "填"),
            "tiao" to listOf("条", "跳", "挑"),
            "ting" to listOf("听", "停", "挺"),
            "tong" to listOf("同", "通", "痛", "童"),
            "tou" to listOf("头", "偷", "投"),
            "tu" to listOf("图", "兔", "土", "吐"),
            "tuan" to listOf("团"),
            "tui" to listOf("推", "腿", "退"),
            "tuo" to listOf("脱", "拖"),
            "wa" to listOf("哇", "挖", "娃"),
            "wai" to listOf("外", "歪"),
            "wan" to listOf("玩", "晚", "完", "万"),
            "wang" to listOf("王", "忘", "网", "望"),
            "wei" to listOf("为", "味", "喂", "位", "微"),
            "wen" to listOf("问", "文", "温", "闻"),
            "wo" to listOf("我", "卧", "窝"),
            "wu" to listOf("五", "无", "物", "午", "屋"),
            "xi" to listOf("喜", "西", "洗", "细", "系"),
            "xia" to listOf("下", "夏", "吓"),
            "xian" to listOf("先", "现", "线", "想"),
            "xiang" to listOf("想", "向", "香", "像", "箱"),
            "xiao" to listOf("小", "笑", "校", "消"),
            "xie" to listOf("谢", "写", "鞋", "些"),
            "xin" to listOf("新", "心", "信", "辛"),
            "xing" to listOf("行", "星", "醒", "性"),
            "xiong" to listOf("熊", "兄", "胸"),
            "xiu" to listOf("修", "休", "秀"),
            "xu" to listOf("需", "许", "续"),
            "xuan" to listOf("选", "旋"),
            "xue" to listOf("学", "雪", "血"),
            "xun" to listOf("寻", "讯"),
            "ya" to listOf("呀", "压", "牙", "鸭"),
            "yan" to listOf("眼", "言", "颜", "烟", "盐"),
            "yang" to listOf("样", "阳", "羊", "养"),
            "yao" to listOf("要", "药", "咬", "腰"),
            "ye" to listOf("也", "夜", "叶", "爷"),
            "yi" to listOf("一", "以", "意", "已", "衣", "医"),
            "yin" to listOf("因", "音", "银", "饮"),
            "ying" to listOf("应", "影", "赢", "英"),
            "yong" to listOf("用", "泳", "勇"),
            "you" to listOf("有", "又", "友", "右", "游"),
            "yu" to listOf("雨", "鱼", "语", "与", "玉"),
            "yuan" to listOf("远", "园", "元", "愿"),
            "yue" to listOf("月", "越", "乐", "约"),
            "yun" to listOf("云", "运", "晕"),
            "za" to listOf("咋", "杂"),
            "zai" to listOf("在", "再", "灾"),
            "zan" to listOf("赞", "咱"),
            "zang" to listOf("脏", "藏"),
            "zao" to listOf("早", "造", "找"),
            "ze" to listOf("则", "责"),
            "zen" to listOf("怎"),
            "zeng" to listOf("增"),
            "zha" to listOf("炸", "眨"),
            "zhai" to listOf("宅", "摘"),
            "zhan" to listOf("站", "战", "展"),
            "zhang" to listOf("张", "长", "章"),
            "zhao" to listOf("找", "照", "招", "着"),
            "zhe" to listOf("这", "着", "者"),
            "zhen" to listOf("真", "针", "阵"),
            "zheng" to listOf("正", "整", "争"),
            "zhi" to listOf("只", "知", "纸", "直", "指", "制"),
            "zhong" to listOf("中", "重", "种", "钟"),
            "zhou" to listOf("周", "粥", "州"),
            "zhu" to listOf("主", "住", "猪", "祝", "注"),
            "zhua" to listOf("抓"),
            "zhuan" to listOf("转", "专", "赚"),
            "zhuang" to listOf("装", "撞"),
            "zhui" to listOf("追"),
            "zhun" to listOf("准"),
            "zhuo" to listOf("桌", "捉"),
            "zi" to listOf("字", "自", "子", "紫"),
            "zong" to listOf("总", "纵"),
            "zou" to listOf("走"),
            "zu" to listOf("足", "组", "租"),
            "zui" to listOf("最", "嘴", "醉"),
            "zun" to listOf("尊"),
            "zuo" to listOf("做", "坐", "左", "作", "昨")
        )
    }
}
