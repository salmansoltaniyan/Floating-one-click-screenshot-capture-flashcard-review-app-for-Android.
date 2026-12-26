package com.salman.screenshotsaver.data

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
    val createdAt: Long,
    val updatedAt: Long,
    val images: List<CardImage>
)

data class CaptureResult(
    val cardId: Long,
    val cardNumber: Int,
    val imageId: Long,
    val imageCount: Int
)
