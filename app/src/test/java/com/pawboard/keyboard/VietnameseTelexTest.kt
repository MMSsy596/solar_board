package com.pawboard.keyboard

import com.pawboard.keyboard.engine.TelexEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VietnameseTelexTest {
    private fun type(input: String): String {
        val e = TelexEngine()
        input.forEach { e.processChar(it) }
        return e.composingText
    }

    @Test
    fun everydayVietnameseWordsAndOutOfOrderTones() {
        val cases = listOf(
            "tieengs" to "tiếng",
            "tiengse" to "tiếng",
            "vieetj" to "việt",
            "viejte" to "việt",
            "dduowngf" to "đường",
            "duongwf" to "dường",
            "duongfd" to "đuongf".replace("f", "").let { "đuòng" },
            "duongwfd" to "đường",
            "duongfdw" to "đường",
            "thuowngf" to "thường",
            "thuongwf" to "thường",
            "nuowcs" to "nước",
            "nuocws" to "nước",
            "nuocsw" to "nước",
            "nguowif" to "người",
            "cuowif" to "cười",
            "tuowis" to "tưới",
            "mootj" to "một",
            "nguowcs" to "ngước",
            "truowcs" to "trước",
            "nguyeenx" to "nguyễn",
            "nghieengs" to "nghiếng",
            "hoaf" to "hòa",
            "khoer" to "khỏe",
            "thuyr" to "thủy",
            "tuyf" to "tùy",
            "xoas" to "xóa",
            "hoanf" to "hoàn",
            "huyfnh" to "huỳnh",
            "thuwong" to "thương",
            "dduwongf" to "đường",
            "nguwowif" to "người",
            "xoaif" to "xoài",
            "khoays" to "khoáy",
            "mefo" to "mèo",
            "meof" to "mèo",
            "gif" to "gì",
            "giaf" to "già",
            "giowf" to "giờ",
            "giuowngf" to "giường",
            "banj" to "bạn",
            "khong" to "khong",
            "khoong" to "không",
            "dduowcj" to "được",
            "duocwj" to "dược",
            "duocwjd" to "được",
            "suwax" to "sữa",
            "muwa" to "mưa",
            "luwar" to "lửa",
            "vuwaf" to "vừa",
            "nhuw" to "như",
            "nhw" to "như",
            "twf" to "từ",
            "swr" to "sử",
            "wf" to "ừ",
            "ws" to "ứ",
            "uowcs" to "ước",
            "ww" to "w"
        )
        val failures = mutableListOf<String>()
        for ((raw, expected) in cases) {
            val actual = type(raw)
            if (actual != expected) {
                failures.add("'$raw': expected='$expected' actual='$actual'")
            }
        }
        assertTrue("Telex mismatches:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    @Test
    fun quOnsetGlideNeverCorruptsToHornU() {
        assertEquals("quơ", type("quow"))
        assertEquals("quở", type("quowr"))
        assertEquals("quw", type("quw"))
        assertEquals("quý", type("quys"))
        assertEquals("quỳ", type("quyf"))
        assertEquals("quả", type("quar"))
        assertEquals("quáy", type("quays"))
        assertEquals("quá", type("quas"))
        assertEquals("quốc", type("quoocs"))
    }

    @Test
    fun freePositionDAndEnglishUndoWorkSmoothly() {
        assertEquals("đi", type("ddi"))
        assertEquals("đi", type("did"))
        assertEquals("did", type("didd"))
        assertEquals("đa", type("dad"))
        assertEquals("dad", type("dadd"))
        assertEquals("đang", type("dangd"))
        assertEquals("Đ", type("DD"))
        assertEquals("ĐƯỜNG", type("DDUOWNGF"))
        assertEquals("TIẾNG", type("TIEENGS"))
    }

    @Test
    fun undoModifiersAndTonesCleanly() {
        assertEquals("thuow", type("thuoww"))
        assertEquals("cas", type("cass"))
        assertEquals("ba", type("bafz"))
        assertEquals("méo", type("meofs"))
        assertEquals("bà", type("basf"))
        assertEquals("bã", type("barx"))
        assertEquals("bả", type("bajr"))
        assertEquals("aa", type("aaa"))
        assertEquals("ee", type("eee"))
        assertEquals("oo", type("ooo"))
        assertEquals("uw", type("uww"))
        assertEquals("w", type("ww"))
    }

    @Test
    fun smartTonePlacementSlidesAutomaticallyAsYouType() {
        assertEquals("hoàn", type("hofan"))
        assertEquals("hoán", type("hosan"))
        assertEquals("toán", type("tosan"))
        assertEquals("tiéng", type("tiseng"))
        assertEquals("tiếng", type("tisenge"))
        assertEquals("cười", type("cufoiw"))
        assertEquals("người", type("ngufoiw"))
        assertEquals("đường", type("ddufowng"))
        assertEquals("mèo", type("mefo"))

        // Explicit modern tone toggle (hoà, khoẻ, thuỷ)
        val modern = TelexEngine().apply { modernTonePlacement = true }
        "hoaf".forEach { modern.processChar(it) }
        assertEquals("hoà", modern.composingText)
        modern.reset()
        "khoer".forEach { modern.processChar(it) }
        assertEquals("khoẻ", modern.composingText)
        modern.reset()
        "thuyr".forEach { modern.processChar(it) }
        assertEquals("thuỷ", modern.composingText)
    }
}
