package com.pawboard.keyboard

import com.pawboard.keyboard.config.ConfigJsonCodec
import com.pawboard.keyboard.config.ConfigParseResult
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.TypingConfig
import com.pawboard.keyboard.data.MediaItem
import com.pawboard.keyboard.data.MediaSuggester
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSuggesterTest {
    @Test
    fun suggestsTrendingMemeAndLoveMediaForVietnameseAndEnglishKeywords() {
        assertTrue(MediaSuggester.suggestIds("không").contains("gif_meme_no.gif"))
        assertTrue(MediaSuggester.suggestIds("khong").contains("m_no"))
        assertTrue(MediaSuggester.suggestIds("no").contains("gif_meme_no.gif"))
        assertTrue(MediaSuggester.suggestIds("", "vô tri").contains("gif_meme_stare.gif"))
        assertTrue(MediaSuggester.suggestIds("", "cháy túi").contains("gif_meme_broke.gif"))
        assertTrue(MediaSuggester.suggestIds("bonk").contains("gif_meme_bonk.gif"))
        assertTrue(MediaSuggester.suggestIds("", "xin vía").contains("gif_meme_xinvia.gif"))
        assertTrue(MediaSuggester.suggestIds("", "lì xì").contains("gif_meme_lixi.gif"))
        assertTrue(MediaSuggester.suggestIds("deadline").contains("m_deadline"))
        assertTrue(MediaSuggester.suggestIds("đỉnh").contains("gif_meme_fire.gif"))
        assertTrue(MediaSuggester.suggestIds("sus").contains("gif_meme_sus.gif"))
        assertTrue(MediaSuggester.suggestIds("ôm").contains("gif_love_hug.gif"))
        assertTrue(MediaSuggester.suggestIds("hôn").contains("gif_love_kiss.gif"))
        assertTrue(MediaSuggester.suggestIds("nhớ").contains("gif_love_miss.gif"))
        assertTrue(MediaSuggester.suggestIds("", "ngủ ngon").contains("gif_love_goodnight.gif"))
        assertTrue(MediaSuggester.suggestIds("", "trà sữa").contains("gif_daily_boba.gif"))
        assertTrue(MediaSuggester.suggestIds("chạy").contains("gif_daily_run.gif"))
        // New 5 sticker packs
        assertTrue(MediaSuggester.suggestIds("mèo").contains("pk_cat_rich"))
        assertTrue(MediaSuggester.suggestIds("", "húp trà").contains("pk_cat_smug_sip"))
        assertTrue(MediaSuggester.suggestIds("", "về lương").contains("pk_off_salary"))
        assertTrue(MediaSuggester.suggestIds("", "cuối tuần").contains("pk_off_weekend"))
        assertTrue(MediaSuggester.suggestIds("sếp").contains("pk_off_ok_boss"))
        assertTrue(MediaSuggester.suggestIds("", "chúc tết").contains("pk_tet_chucmung"))
        assertTrue(MediaSuggester.suggestIds("", "sinh nhật").contains("pk_tet_sinh_nhat"))
        assertTrue(MediaSuggester.suggestIds("", "nắm tay").contains("pk_cp_hold_hand"))
        assertTrue(MediaSuggester.suggestIds("", "xem phim").contains("pk_cp_movie"))
        assertTrue(MediaSuggester.suggestIds("phở").contains("pk_fd_pho"))
        assertTrue(MediaSuggester.suggestIds("lẩu").contains("pk_fd_lau"))
        assertTrue(MediaSuggester.suggestIds("pizza").contains("pk_fd_pizza"))
        // 5 new meme packs (CN biaoqing, cat, dog, bear, human)
        assertTrue(MediaSuggester.suggestIds("biaoqing").contains("pk_mcn_smug"))
        assertTrue(MediaSuggester.suggestIds("", "cạn lời").contains("pk_mcn_speechless"))
        assertTrue(MediaSuggester.suggestIds("", "tức điên").contains("pk_mcn_rage"))
        assertTrue(MediaSuggester.suggestIds("", "bay hồn").contains("pk_mcn_soul"))
        assertTrue(MediaSuggester.suggestIds("popcat").contains("pk_mcat_pop"))
        assertTrue(MediaSuggester.suggestIds("cheems").contains("pk_mdog_buff"))
        assertTrue(MediaSuggester.suggestIds("capybara").contains("pk_mbear_capy"))
        assertTrue(MediaSuggester.suggestIds("", "trầm cảm").contains("pk_mbear_depress"))
        assertTrue(MediaSuggester.suggestIds("", "nổ não").contains("pk_mhum_mindblown"))
        assertTrue(MediaSuggester.suggestIds("", "toang rồi").contains("pk_mhum_sweat"))
        assertTrue(MediaSuggester.suggestIds("unrelatedxyz").isEmpty())
    }

    @Test
    fun resolvesItemsRespectingLimitAndDeduplicating() {
        val stickers = listOf(
            MediaItem("m_no", "KHÔNG!", "st_no.png", "image/png", true, "meme"),
            MediaItem("om", "Ôm chặt", "st_om.png", "image/png", true, "love")
        )
        val gifs = listOf(
            MediaItem("gif_meme_no.gif", "KHÔNG!", "meme_no.gif", "image/gif", true, "meme"),
            MediaItem("gif_love_hug.gif", "Ôm chặt", "love_hug.gif", "image/gif", true, "love")
        )
        val hits = MediaSuggester.suggestItems("không", "", stickers, gifs, limit = 2)
        assertEquals(2, hits.size)
        assertEquals("gif_meme_no.gif", hits[0].id)
        assertEquals("m_no", hits[1].id)
        assertEquals(1, MediaSuggester.suggestItems("ôm", "", stickers, gifs, limit = 1).size)
    }

    @Test
    fun suggestMediaOnTypeDefaultsTrueAndRoundTripsJson() {
        assertTrue(TypingConfig().suggestMediaOnType)
        val legacy = ConfigJsonCodec.decode("""{"schemaVersion":1,"typing":{"autoCapitalize":true}}""") as ConfigParseResult.Success
        assertTrue(legacy.config.typing.suggestMediaOnType)

        val off = KeyboardConfig(typing = TypingConfig(suggestMediaOnType = false))
        val decoded = ConfigJsonCodec.decode(ConfigJsonCodec.encode(off, pretty = false)) as ConfigParseResult.Success
        assertFalse(decoded.config.typing.suggestMediaOnType)
    }
}
