package com.tgvault.app.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tgvault.app.R

/**
 * Typography TeleVault (bộ thiết kế Stitch, 2026-12):
 * - Headline: Mulish (700)
 * - Title/Body/Label: Instrument Sans
 * - Số liệu kích thước/tốc độ: Spline Sans Mono ([TgTextStyles.monoSm])
 * Font variable nhúng trong res/font (OFL — google/fonts).
 */

val FontHeadline = FontFamily(Font(R.font.mulish, FontWeight.Bold))
val FontBody = FontFamily(Font(R.font.instrument_sans, FontWeight.Normal))
val FontMono = FontFamily(Font(R.font.spline_sans_mono, FontWeight.Medium))

/** Map token Stitch → slot Material 3. */
val TgTypography =
    Typography(
        // headline-lg-mobile: 28/36/-0.25/700 Mulish — tiêu đề màn hình
        headlineLarge =
            TextStyle(
                fontFamily = FontHeadline,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                letterSpacing = (-0.25).sp,
            ),
        // headline-md: 22/28/700 Mulish — tiêu đề phụ (empty state…)
        headlineMedium =
            TextStyle(
                fontFamily = FontHeadline,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                letterSpacing = 0.sp,
            ),
        // title-md: 16/24/600 Instrument Sans — tên tệp, tiêu đề card
        titleMedium =
            TextStyle(
                fontFamily = FontBody,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.sp,
            ),
        // body-lg: 15/22/400
        bodyLarge =
            TextStyle(
                fontFamily = FontBody,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                letterSpacing = 0.sp,
            ),
        // body-md: 13/20/0.1/400
        bodyMedium =
            TextStyle(
                fontFamily = FontBody,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ),
        // label-lg: 14/20/600 — nút bấm, tab
        labelLarge =
            TextStyle(
                fontFamily = FontBody,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ),
        // label-sm: 11/16/0.3/600 — nhãn section header, chip
        labelSmall =
            TextStyle(
                fontFamily = FontBody,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.3.sp,
            ),
    )

/** Style ngoài slot Material: số liệu mono (dung lượng, %, tốc độ). */
object TgTextStyles {
    // mono-sm: 12/16/500 Spline Sans Mono
    val monoSm =
        TextStyle(
            fontFamily = FontMono,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.sp,
        )

    // Số liệu lớn trên dashboard (hero stat)
    val monoHero =
        TextStyle(
            fontFamily = FontMono,
            fontWeight = FontWeight.Medium,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            letterSpacing = (-0.25).sp,
        )
}
