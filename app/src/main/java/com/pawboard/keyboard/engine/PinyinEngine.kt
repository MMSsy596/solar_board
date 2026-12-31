package com.pawboard.keyboard.engine

/**
 * Lightweight offline Pinyin -> Hanzi / phrase composer.
 * Supports full-phrase matching, syllable-prefix matching, and raw Pinyin fallback.
 * Built-in dictionary focuses on everyday conversation words to stay compact & fast.
 */
class PinyinEngine {
    private val buffer = StringBuilder()

    val composingText: String
        get() = buffer.toString()

    val isComposing: Boolean
        get() = buffer.isNotEmpty()

    fun reset() {
        buffer.clear()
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

    fun candidates(): List<String> {
        val raw = buffer.toString().lowercase()
        if (raw.isEmpty()) return emptyList()
        val result = linkedSetOf<String>()

        // 1. Exact phrase match
        PHRASE_DICT[raw]?.forEach { result.add(it) }

        // 2. Exact syllable match
        SYLLABLE_DICT[raw]?.forEach { result.add(it) }

        // 3. Multi-syllable greedy segmentation (e.g., "nihao" -> "你" + "好")
        val segmented = segmentToHanzi(raw)
        if (segmented != null) {
            result.add(segmented)
        }

        // 4. Prefix matches for phrases (shows useful completions while typing)
        if (raw.length >= 2) {
            PHRASE_DICT.entries
                .filter { it.key.startsWith(raw) && it.key != raw }
                .take(4)
                .forEach { entry -> entry.value.firstOrNull()?.let { result.add(it) } }
        }

        // 5. Prefix matches for single syllables
        if (result.size < 8) {
            SYLLABLE_DICT.entries
                .filter { it.key.startsWith(raw) && it.key != raw }
                .take(6)
                .forEach { entry -> entry.value.firstOrNull()?.let { result.add(it) } }
        }

        // 6. Always keep raw text selectable at the end
        if (result.isEmpty()) {
            result.add(raw)
        }
        return result.take(12)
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

    companion object {
        private val PHRASE_DICT: Map<String, List<String>> = mapOf(
            "nihao" to listOf("你好", "拟好"),
            "xiexie" to listOf("谢谢"),
            "duibuqi" to listOf("对不起"),
            "meiguanxi" to listOf("没关系"),
            "zaijian" to listOf("再见"),
            "zaoshanghao" to listOf("早上好"),
            "wanshanghao" to listOf("晚上好"),
            "wanan" to listOf("晚安"),
            "woaini" to listOf("我爱你"),
            "xihuan" to listOf("喜欢"),
            "kaixin" to listOf("开心"),
            "haode" to listOf("好的"),
            "buhai" to listOf("不害"),
            "weishenme" to listOf("为什么"),
            "zenme" to listOf("怎么"),
            "zhende" to listOf("真的"),
            "shenme" to listOf("什么"),
            "meiyou" to listOf("没有"),
            "keyi" to listOf("可以"),
            "zhidao" to listOf("知道"),
            "jintian" to listOf("今天"),
            "mingtian" to listOf("明天"),
            "zuotian" to listOf("昨天"),
            "xianzai" to listOf("现在"),
            "shijian" to listOf("时间"),
            "pengyou" to listOf("朋友"),
            "jiaren" to listOf("家人"),
            "zhongguo" to listOf("中国"),
            "zhongwen" to listOf("中文"),
            "yuenan" to listOf("越南"),
            "yingwen" to listOf("英文"),
            "riyu" to listOf("日语"),
            "hanyu" to listOf("韩语"),
            "xiaomao" to listOf("小猫", "🐱"),
            "keai" to listOf("可爱"),
            "haha" to listOf("哈哈", "哈哈哈"),
            "baha" to listOf("巴哈"),
            "chifan" to listOf("吃饭"),
            "shuijiao" to listOf("睡觉"),
            "heishui" to listOf("喝水"),
            "jiayou" to listOf("加油"),
            "dajia" to listOf("大家"),
            "women" to listOf("我们"),
            "nimen" to listOf("你们"),
            "tamen" to listOf("他们")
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
