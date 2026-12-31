package com.pawboard.keyboard.config

data class ThemePreset(
    val id: String,
    val name: String,
    val description: String,
    val colors: ThemeColors,
    val mascot: MascotConfig,
    val layoutOverride: (LayoutConfig) -> LayoutConfig = { it }
)

object ThemePresets {
    val sakuraCat = ThemePreset(
        id = "sakura_cat",
        name = "Sakura Cat",
        description = "Xám phấn dịu, phím trắng bo tròn, nút Gửi hồng & mèo đen",
        colors = ThemeColors(
            keyboardBg = 0xFFE8ECF2.toInt(),
            toolbarBg = 0xFFEEF2F7.toInt(),
            keyBg = 0xFFFFFFFF.toInt(),
            keyPressedBg = 0xFFDCE3ED.toInt(),
            keyText = 0xFF2B2F38.toInt(),
            modifierKeyBg = 0xFFC2CAD6.toInt(),
            modifierKeyPressedBg = 0xFFABB5C4.toInt(),
            modifierKeyText = 0xFF313744.toInt(),
            accentBg = 0xFFF26682.toInt(),
            accentPressedBg = 0xFFDC4F6C.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x20000000,
            borderColor = 0x1D000000,
            toolbarIconColor = 0xFF3E4656.toInt(),
            composingPillBg = 0xFFF26682.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFF08A24.toInt(),
            popupBg = 0xFFFFFFFF.toInt(),
            popupText = 0xFF1F2430.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.CAT,
            positionRatio = 0.81f,
            bodyColor = 0xFF1C1C22.toInt(),
            innerEarColor = 0xFFF6A0BE.toInt(),
            eyeColor = 0xFFFFFFFF.toInt(),
            pupilColor = 0xFF1C1C22.toInt(),
            cheekColor = 0xFFFFB2C8.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.PAW,
            pawPrintMotion = PawPrintMotion.FALL_DOWN,
            pawPrintColor = 0xFF2B2F38.toInt(),
            pawPrintOpacity = 0.62f
        )
    )

    val strawberryMilk = ThemePreset(
        id = "strawberry_milk",
        name = "Strawberry Milk",
        description = "Hồng sữa dâu ngọt ngào, phím kem mịn & mèo trắng má hồng",
        colors = ThemeColors(
            keyboardBg = 0xFFFBE7EE.toInt(),
            toolbarBg = 0xFFFDF0F4.toInt(),
            keyBg = 0xFFFFFCFD.toInt(),
            keyPressedBg = 0xFFF5D3DF.toInt(),
            keyText = 0xFF5A3745.toInt(),
            modifierKeyBg = 0xFFEECAD7.toInt(),
            modifierKeyPressedBg = 0xFFE3B5C6.toInt(),
            modifierKeyText = 0xFF5A3745.toInt(),
            accentBg = 0xFFEC7296.toInt(),
            accentPressedBg = 0xFFD95A80.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1E8C4058,
            borderColor = 0x22EC7296,
            toolbarIconColor = 0xFF7B4C5E.toInt(),
            composingPillBg = 0xFFEC7296.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFE87A4A.toInt(),
            popupBg = 0xFFFFFCFD.toInt(),
            popupText = 0xFF5A3745.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.CAT,
            positionRatio = 0.81f,
            bodyColor = 0xFFFFFFFF.toInt(),
            innerEarColor = 0xFFFFA8C2.toInt(),
            eyeColor = 0xFF422833.toInt(),
            pupilColor = 0xFF2B1820.toInt(),
            cheekColor = 0xFFFFA8C2.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.HEART,
            pawPrintMotion = PawPrintMotion.FLOAT_UP,
            pawPrintColor = 0xFFEC7296.toInt(),
            pawPrintOpacity = 0.7f
        )
    )

    val peachMochi = ThemePreset(
        id = "peach_mochi",
        name = "Peach Mochi",
        description = "Cam đào mochi mềm mại, ấm mắt & tim đào rơi nhẹ",
        colors = ThemeColors(
            keyboardBg = 0xFFF9E9E2.toInt(),
            toolbarBg = 0xFFFDF2EC.toInt(),
            keyBg = 0xFFFFFCFA.toInt(),
            keyPressedBg = 0xFFF2D6CA.toInt(),
            keyText = 0xFF593D33.toInt(),
            modifierKeyBg = 0xFFEBCFC2.toInt(),
            modifierKeyPressedBg = 0xFFDFBBA9.toInt(),
            modifierKeyText = 0xFF593D33.toInt(),
            accentBg = 0xFFEA8A78.toInt(),
            accentPressedBg = 0xFFD87260.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D8C4E38,
            borderColor = 0x20EA8A78,
            toolbarIconColor = 0xFF7D5648.toInt(),
            composingPillBg = 0xFFEA8A78.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFE06E4B.toInt(),
            popupBg = 0xFFFFFCFA.toInt(),
            popupText = 0xFF593D33.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.BUNNY,
            positionRatio = 0.81f,
            bodyColor = 0xFFFFF5EF.toInt(),
            innerEarColor = 0xFFFFB4A2.toInt(),
            eyeColor = 0xFF4A2F26.toInt(),
            pupilColor = 0xFF2D1C16.toInt(),
            cheekColor = 0xFFFFB09E.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.PAW,
            pawPrintMotion = PawPrintMotion.FALL_DOWN,
            pawPrintColor = 0xFFEA8A78.toInt(),
            pawPrintOpacity = 0.65f
        )
    )

    val lavenderDream = ThemePreset(
        id = "lavender_dream",
        name = "Lavender Dream",
        description = "Oải hương tím pastel mơ màng & sao lấp lánh bay lên",
        colors = ThemeColors(
            keyboardBg = 0xFFECE6F6.toInt(),
            toolbarBg = 0xFFF3EFFB.toInt(),
            keyBg = 0xFFFFFEFF.toInt(),
            keyPressedBg = 0xFFDBD0EE.toInt(),
            keyText = 0xFF413556.toInt(),
            modifierKeyBg = 0xFFD5CAE8.toInt(),
            modifierKeyPressedBg = 0xFFC3B5DC.toInt(),
            modifierKeyText = 0xFF413556.toInt(),
            accentBg = 0xFF9C7EC8.toInt(),
            accentPressedBg = 0xFF8565B5.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1E4A3070,
            borderColor = 0x209C7EC8,
            toolbarIconColor = 0xFF5F4E7B.toInt(),
            composingPillBg = 0xFF9C7EC8.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFE58AA0.toInt(),
            popupBg = 0xFFFFFEFF.toInt(),
            popupText = 0xFF413556.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.BUNNY,
            positionRatio = 0.80f,
            bodyColor = 0xFFFFFFFF.toInt(),
            innerEarColor = 0xFFD2B8F2.toInt(),
            eyeColor = 0xFF362A4A.toInt(),
            pupilColor = 0xFF21182E.toInt(),
            cheekColor = 0xFFF7B2D0.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.STAR,
            pawPrintMotion = PawPrintMotion.FLOAT_UP,
            pawPrintColor = 0xFF9C7EC8.toInt(),
            pawPrintOpacity = 0.72f
        )
    )

    val cloudBunny = ThemePreset(
        id = "cloud_bunny",
        name = "Cloud Bunny",
        description = "Xanh trời mây bông dịu mắt & thỏ trắng đáng yêu",
        colors = ThemeColors(
            keyboardBg = 0xFFE1EEF9.toInt(),
            toolbarBg = 0xFFECF4FC.toInt(),
            keyBg = 0xFFFFFFFF.toInt(),
            keyPressedBg = 0xFFCFE2F5.toInt(),
            keyText = 0xFF28425B.toInt(),
            modifierKeyBg = 0xFFBCD3EA.toInt(),
            modifierKeyPressedBg = 0xFFA5C2DF.toInt(),
            modifierKeyText = 0xFF233A52.toInt(),
            accentBg = 0xFF5FA6E8.toInt(),
            accentPressedBg = 0xFF458DD1.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D205080,
            borderColor = 0x205FA6E8,
            toolbarIconColor = 0xFF385778.toInt(),
            composingPillBg = 0xFF5FA6E8.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFFF886A.toInt(),
            popupBg = 0xFFFFFFFF.toInt(),
            popupText = 0xFF21374D.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.BUNNY,
            positionRatio = 0.80f,
            bodyColor = 0xFFFFFFFF.toInt(),
            innerEarColor = 0xFFFFB2C9.toInt(),
            eyeColor = 0xFF263238.toInt(),
            pupilColor = 0xFF1A2429.toInt(),
            cheekColor = 0xFFFFB2C9.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.HEART,
            pawPrintMotion = PawPrintMotion.FLOAT_UP,
            pawPrintColor = 0xFFF48FB1.toInt(),
            pawPrintOpacity = 0.7f
        )
    )

    val mintMacaron = ThemePreset(
        id = "mint_macaron",
        name = "Mint Macaron",
        description = "Xanh bạc hà mát lành & ếch con má hồng tinh nghịch",
        colors = ThemeColors(
            keyboardBg = 0xFFDEF1EC.toInt(),
            toolbarBg = 0xFFE9F7F3.toInt(),
            keyBg = 0xFFFAFFFD.toInt(),
            keyPressedBg = 0xFFC6E5DD.toInt(),
            keyText = 0xFF234740.toInt(),
            modifierKeyBg = 0xFFB8DCD3.toInt(),
            modifierKeyPressedBg = 0xFFA2CEC3.toInt(),
            modifierKeyText = 0xFF1F403A.toInt(),
            accentBg = 0xFF4EB09F.toInt(),
            accentPressedBg = 0xFF3A9686.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D1E554B,
            borderColor = 0x224EB09F,
            toolbarIconColor = 0xFF2F5E55.toInt(),
            composingPillBg = 0xFF4EB09F.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFE89048.toInt(),
            popupBg = 0xFFFAFFFD.toInt(),
            popupText = 0xFF234740.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.FROG,
            positionRatio = 0.80f,
            bodyColor = 0xFF6EC4A8.toInt(),
            innerEarColor = 0xFFB5E9D6.toInt(),
            eyeColor = 0xFFFFFFFF.toInt(),
            pupilColor = 0xFF1A302B.toInt(),
            cheekColor = 0xFFFFACB8.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.DOT,
            pawPrintMotion = PawPrintMotion.FLOAT_UP,
            pawPrintColor = 0xFF4EB09F.toInt(),
            pawPrintOpacity = 0.65f
        )
    )

    val butterShiba = ThemePreset(
        id = "butter_shiba",
        name = "Butter Shiba",
        description = "Kem bơ ấm áp, phím tròn & cún Shiba má phính",
        colors = ThemeColors(
            keyboardBg = 0xFFF5ECDC.toInt(),
            toolbarBg = 0xFFFAF3E8.toInt(),
            keyBg = 0xFFFFFDF9.toInt(),
            keyPressedBg = 0xFFEBDCC2.toInt(),
            keyText = 0xFF4D3A2A.toInt(),
            modifierKeyBg = 0xFFDEC8A8.toInt(),
            modifierKeyPressedBg = 0xFFCDB490.toInt(),
            modifierKeyText = 0xFF4A3728.toInt(),
            accentBg = 0xFFE39248.toInt(),
            accentPressedBg = 0xFFCC7B32.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D604010,
            borderColor = 0x209C7040,
            toolbarIconColor = 0xFF6F533A.toInt(),
            composingPillBg = 0xFFE39248.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFD9534F.toInt(),
            popupBg = 0xFFFFFDF9.toInt(),
            popupText = 0xFF4A3728.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.SHIBA,
            positionRatio = 0.81f,
            bodyColor = 0xFFE39A50.toInt(),
            innerEarColor = 0xFFFFEAD0.toInt(),
            eyeColor = 0xFF2B2118.toInt(),
            pupilColor = 0xFF1C140E.toInt(),
            cheekColor = 0xFFFFA590.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.PAW,
            pawPrintMotion = PawPrintMotion.FALL_DOWN,
            pawPrintColor = 0xFFB06D35.toInt(),
            pawPrintOpacity = 0.62f
        )
    )

    val honeyFox = ThemePreset(
        id = "honey_fox",
        name = "Honey Fox",
        description = "Mật ong mơ dịu & cáo nhỏ tai bông bắn sao lung linh",
        colors = ThemeColors(
            keyboardBg = 0xFFFBEFE3.toInt(),
            toolbarBg = 0xFFFDF6EE.toInt(),
            keyBg = 0xFFFFFCF8.toInt(),
            keyPressedBg = 0xFFF1DBC6.toInt(),
            keyText = 0xFF543929.toInt(),
            modifierKeyBg = 0xFFE8CEB6.toInt(),
            modifierKeyPressedBg = 0xFFDAB99B.toInt(),
            modifierKeyText = 0xFF543929.toInt(),
            accentBg = 0xFFDF8252.toInt(),
            accentPressedBg = 0xFFC96B3B.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D784020,
            borderColor = 0x20DF8252,
            toolbarIconColor = 0xFF7A533C.toInt(),
            composingPillBg = 0xFFDF8252.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFD95B43.toInt(),
            popupBg = 0xFFFFFCF8.toInt(),
            popupText = 0xFF543929.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.FOX,
            positionRatio = 0.80f,
            bodyColor = 0xFFE07D4C.toInt(),
            innerEarColor = 0xFFFFF1E3.toInt(),
            eyeColor = 0xFF2E1E16.toInt(),
            pupilColor = 0xFF1D120D.toInt(),
            cheekColor = 0xFFFFAC96.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.STAR,
            pawPrintMotion = PawPrintMotion.BURST,
            pawPrintColor = 0xFFE69850.toInt(),
            pawPrintOpacity = 0.72f
        )
    )

    val matchaFrog = ThemePreset(
        id = "matcha_frog",
        name = "Matcha Frog",
        description = "Xanh matcha dịu mắt, viền mảnh & ếch con tươi tắn",
        colors = ThemeColors(
            keyboardBg = 0xFFDFEBE0.toInt(),
            toolbarBg = 0xFFE9F2E9.toInt(),
            keyBg = 0xFFFBFFFA.toInt(),
            keyPressedBg = 0xFFC9DEC9.toInt(),
            keyText = 0xFF29402B.toInt(),
            modifierKeyBg = 0xFFB8CFB9.toInt(),
            modifierKeyPressedBg = 0xFFA2BCA4.toInt(),
            modifierKeyText = 0xFF243A26.toInt(),
            accentBg = 0xFF58A36D.toInt(),
            accentPressedBg = 0xFF428A56.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D184020,
            borderColor = 0x2458A36D,
            toolbarIconColor = 0xFF385A3B.toInt(),
            composingPillBg = 0xFF58A36D.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFE68A2E.toInt(),
            popupBg = 0xFFFBFFFA.toInt(),
            popupText = 0xFF243A26.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.FROG,
            positionRatio = 0.80f,
            bodyColor = 0xFF70BA78.toInt(),
            innerEarColor = 0xFFB4E6B8.toInt(),
            eyeColor = 0xFFFFFFFF.toInt(),
            pupilColor = 0xFF1E2B1E.toInt(),
            cheekColor = 0xFFFFA8B0.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.PAW,
            pawPrintMotion = PawPrintMotion.FALL_DOWN,
            pawPrintColor = 0xFF4F9A65.toInt(),
            pawPrintOpacity = 0.65f
        )
    )

    val taroMilkTea = ThemePreset(
        id = "taro_milk_tea",
        name = "Taro Milk Tea",
        description = "Trà sữa khoai môn trầm nhẹ & gấu nhỏ ấm áp",
        colors = ThemeColors(
            keyboardBg = 0xFFE9E4F0.toInt(),
            toolbarBg = 0xFFF2EEF7.toInt(),
            keyBg = 0xFFFDFBFF.toInt(),
            keyPressedBg = 0xFFD9D0E5.toInt(),
            keyText = 0xFF443952.toInt(),
            modifierKeyBg = 0xFFCEC5DC.toInt(),
            modifierKeyPressedBg = 0xFFBCB0CE.toInt(),
            modifierKeyText = 0xFF443952.toInt(),
            accentBg = 0xFF8E77B6.toInt(),
            accentPressedBg = 0xFF775FA2.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D40305A,
            borderColor = 0x208E77B6,
            toolbarIconColor = 0xFF5F5174.toInt(),
            composingPillBg = 0xFF8E77B6.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFE8866C.toInt(),
            popupBg = 0xFFFDFBFF.toInt(),
            popupText = 0xFF443952.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.BEAR,
            positionRatio = 0.80f,
            bodyColor = 0xFF9E88BE.toInt(),
            innerEarColor = 0xFFE5DBF5.toInt(),
            eyeColor = 0xFF2D223C.toInt(),
            pupilColor = 0xFF1D1528.toInt(),
            cheekColor = 0xFFF4B4CB.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.HEART,
            pawPrintMotion = PawPrintMotion.FALL_DOWN,
            pawPrintColor = 0xFF8E77B6.toInt(),
            pawPrintOpacity = 0.65f
        )
    )

    val cocoaBear = ThemePreset(
        id = "cocoa_bear",
        name = "Cocoa Bear",
        description = "Tone mocha sữa ấm áp & gấu nâu hiền khô",
        colors = ThemeColors(
            keyboardBg = 0xFFECE3DC.toInt(),
            toolbarBg = 0xFFF3ECE7.toInt(),
            keyBg = 0xFFFFFCF9.toInt(),
            keyPressedBg = 0xFFDFD2C8.toInt(),
            keyText = 0xFF45332B.toInt(),
            modifierKeyBg = 0xFFCFC0B4.toInt(),
            modifierKeyPressedBg = 0xFFBCAA9C.toInt(),
            modifierKeyText = 0xFF3E2D26.toInt(),
            accentBg = 0xFF9A6A52.toInt(),
            accentPressedBg = 0xFF82553E.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D3B261C,
            borderColor = 0x1E7B523E,
            toolbarIconColor = 0xFF634B40.toInt(),
            composingPillBg = 0xFF9A6A52.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFD97236.toInt(),
            popupBg = 0xFFFFFCF9.toInt(),
            popupText = 0xFF45332B.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.BEAR,
            positionRatio = 0.80f,
            bodyColor = 0xFF8B5F49.toInt(),
            innerEarColor = 0xFFE6C8B0.toInt(),
            eyeColor = 0xFF231814.toInt(),
            pupilColor = 0xFF1A110E.toInt(),
            cheekColor = 0xFFECA89C.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.PAW,
            pawPrintMotion = PawPrintMotion.FALL_DOWN,
            pawPrintColor = 0xFF8B5F49.toInt(),
            pawPrintOpacity = 0.6f
        )
    )

    val midnightKitty = ThemePreset(
        id = "midnight_kitty",
        name = "Midnight Kitty",
        description = "Dark mode êm dịu, nhấn hồng phấn & mèo trắng mắt sáng",
        colors = ThemeColors(
            keyboardBg = 0xFF202530.toInt(),
            toolbarBg = 0xFF262C38.toInt(),
            keyBg = 0xFF323948.toInt(),
            keyPressedBg = 0xFF454F64.toInt(),
            keyText = 0xFFEDF0F5.toInt(),
            modifierKeyBg = 0xFF282F3C.toInt(),
            modifierKeyPressedBg = 0xFF3B4456.toInt(),
            modifierKeyText = 0xFFBEC7D8.toInt(),
            accentBg = 0xFFE378A8.toInt(),
            accentPressedBg = 0xFFCB6090.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x48000000,
            borderColor = 0x22FFFFFF,
            toolbarIconColor = 0xFFD4DAE6.toInt(),
            composingPillBg = 0xFFE378A8.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFFFB860.toInt(),
            popupBg = 0xFF3D4658.toInt(),
            popupText = 0xFFFFFFFF.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.CAT,
            positionRatio = 0.81f,
            bodyColor = 0xFFF3F5F9.toInt(),
            innerEarColor = 0xFFFFA8C8.toInt(),
            eyeColor = 0xFF232934.toInt(),
            pupilColor = 0xFF191D26.toInt(),
            cheekColor = 0xFFFFA8C8.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.STAR,
            pawPrintMotion = PawPrintMotion.FALL_DOWN,
            pawPrintColor = 0xFFFFC1DA.toInt(),
            pawPrintOpacity = 0.62f
        )
    )

    val solarGlow = ThemePreset(
        id = "solar_glow",
        name = "Solar Glow",
        description = "Xanh trời mây dịu, nút Gửi cam nắng ấm & bé mặt trời Solar",
        colors = ThemeColors(
            keyboardBg = 0xFFDEF0FC.toInt(),
            toolbarBg = 0xFFEBF6FE.toInt(),
            keyBg = 0xFFFFFFFF.toInt(),
            keyPressedBg = 0xFFCBE6F9.toInt(),
            keyText = 0xFF423125.toInt(),
            modifierKeyBg = 0xFFBEE0F6.toInt(),
            modifierKeyPressedBg = 0xFFA5D1EE.toInt(),
            modifierKeyText = 0xFF3A2D24.toInt(),
            accentBg = 0xFFF59B38.toInt(),
            accentPressedBg = 0xFFE08320.toInt(),
            accentText = 0xFFFFFFFF.toInt(),
            shadowColor = 0x1D285880,
            borderColor = 0x24F59B38,
            toolbarIconColor = 0xFF4A647B.toInt(),
            composingPillBg = 0xFFF59B38.toInt(),
            composingPillText = 0xFFFFFFFF.toInt(),
            comboCounterText = 0xFFEA5C45.toInt(),
            popupBg = 0xFFFFFFFF.toInt(),
            popupText = 0xFF423125.toInt()
        ),
        mascot = MascotConfig(
            enabled = true,
            species = MascotSpecies.SOLAR,
            positionRatio = 0.81f,
            bodyColor = 0xFFFFD659.toInt(),
            innerEarColor = 0xFFFFAD3B.toInt(),
            eyeColor = 0xFF3B2314.toInt(),
            pupilColor = 0xFF28170C.toInt(),
            cheekColor = 0xFFFF9678.toInt(),
            showCheeks = true,
            pawPrintStyle = PawPrintStyle.STAR,
            pawPrintMotion = PawPrintMotion.FLOAT_UP,
            pawPrintColor = 0xFFF5A030.toInt(),
            pawPrintOpacity = 0.78f
        )
    )

    val all: List<ThemePreset> = listOf(
        solarGlow,
        sakuraCat,
        strawberryMilk,
        peachMochi,
        lavenderDream,
        cloudBunny,
        mintMacaron,
        butterShiba,
        honeyFox,
        matchaFrog,
        taroMilkTea,
        cocoaBear,
        midnightKitty
    )

    fun applyPreset(base: KeyboardConfig, preset: ThemePreset): KeyboardConfig {
        return base.copy(
            presetId = preset.id,
            colors = preset.colors,
            layout = preset.layoutOverride(base.layout),
            mascot = preset.mascot.copy(
                positionRatio = base.mascot.positionRatio,
                scale = base.mascot.scale,
                pawPrintOpacity = preset.mascot.pawPrintOpacity,
                pawPrintSizeScale = base.mascot.pawPrintSizeScale,
                elasticPawEnabled = base.mascot.elasticPawEnabled,
                eyeTrackingEnabled = base.mascot.eyeTrackingEnabled,
                idleBlinkEnabled = base.mascot.idleBlinkEnabled,
                annoyedOnDeleteHold = base.mascot.annoyedOnDeleteHold,
                showDeleteComboCounter = base.mascot.showDeleteComboCounter,
                customImageFileName = null
            )
        )
    }

    fun findById(id: String): ThemePreset? = all.firstOrNull { it.id == id }
}
