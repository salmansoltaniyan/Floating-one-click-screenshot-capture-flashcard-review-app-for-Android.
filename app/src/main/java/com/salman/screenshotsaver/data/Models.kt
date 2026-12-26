package com.salman.screenshotsaver.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CardFolder(
    val dbValue: String,
    val label: String,
    val colorHex: Long
) {
    HIGH("HIGH", "مهم", 0xFFD32F2F),
    MEDIUM("MEDIUM", "متوسط", 0xFFEF6C00),
    LEARNED("LEARNED", "یاد گرفتم", 0xFF2E7D32);

    companion object {
        fun fromDb(value: String?): CardFolder =
            entries.firstOrNull { it.dbValue == value } ?: HIGH
    }
}

enum class CardSortOrder(
    val prefValue: String,
    val label: String
) {
    NEWEST_FIRST("NEWEST_FIRST", "جدیدترین (آخرین عکس)"),
    OLDEST_FIRST("OLDEST_FIRST", "قدیمی‌ترین (آخرین عکس)"),
    REVIEW_COUNT_ASC("REVIEW_COUNT_ASC", "کمترین مرور (اولویت مرور)"),
    REVIEW_COUNT_DESC("REVIEW_COUNT_DESC", "بیشترین مرور"),
    NUMBER_DESC("NUMBER_DESC", "شماره کارت (نزولی)"),
    NUMBER_ASC("NUMBER_ASC", "شماره کارت (صعودی)");

    companion object {
        fun fromPref(value: String?): CardSortOrder =
            entries.firstOrNull { it.prefValue == value } ?: NEWEST_FIRST
    }
}

data class CardImage(
    val id: Long,
    val cardId: Long,
    val filePath: String,
    val sortOrder: Int,
    val createdAt: Long
)

data class QuestionCard(
    val id: Long,
    val number: Int,
    val folder: CardFolder,
    val note: String,
    val reviewCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val images: List<CardImage>
) {
    /** Always uses the latest screenshot timestamp as the group's timestamp. */
    val lastImageTime: Long
        get() = images.maxOfOrNull { it.createdAt } ?: updatedAt
}

data class CaptureResult(
    val cardId: Long,
    val cardNumber: Int,
    val imageId: Long,
    val imageCount: Int
)

fun sortCards(cards: List<QuestionCard>, order: CardSortOrder): List<QuestionCard> {
    return when (order) {
        CardSortOrder.NEWEST_FIRST -> cards.sortedWith(
            compareByDescending<QuestionCard> { it.lastImageTime }.thenByDescending { it.number }
        )
        CardSortOrder.OLDEST_FIRST -> cards.sortedWith(
            compareBy<QuestionCard> { it.lastImageTime }.thenBy { it.number }
        )
        CardSortOrder.REVIEW_COUNT_ASC -> cards.sortedWith(
            compareBy<QuestionCard> { it.reviewCount }.thenByDescending { it.lastImageTime }
        )
        CardSortOrder.REVIEW_COUNT_DESC -> cards.sortedWith(
            compareByDescending<QuestionCard> { it.reviewCount }.thenByDescending { it.lastImageTime }
        )
        CardSortOrder.NUMBER_DESC -> cards.sortedWith(
            compareByDescending<QuestionCard> { it.number }.thenByDescending { it.lastImageTime }
        )
        CardSortOrder.NUMBER_ASC -> cards.sortedWith(
            compareBy<QuestionCard> { it.number }.thenBy { it.lastImageTime }
        )
    }
}

fun formatCardDateTime(millis: Long): String {
    val fmt = SimpleDateFormat("dd/MM · HH:mm", Locale.US)
    return "\u200E${fmt.format(Date(millis))}\u200E"
}
