package com.salman.screenshotsaver.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class CardRepository(private val context: Context) {

    private val dbHelper = AppDatabaseHelper(context.applicationContext)
    private val dbLock = Any()

    private val screenshotsDir: File by lazy {
        File(context.applicationContext.filesDir, "screenshots").apply {
            if (!exists()) mkdirs()
        }
    }

    private val _cards = MutableStateFlow<List<QuestionCard>>(emptyList())
    val cards: StateFlow<List<QuestionCard>> = _cards.asStateFlow()

    init {
        refreshInMemory()
    }

    suspend fun reload() = withContext(Dispatchers.IO) {
        refreshInMemory()
    }

    private fun refreshInMemory() {
        val loaded = synchronized(dbLock) { loadAllCardsLocked() }
        _cards.value = loaded
    }

    private fun loadAllCardsLocked(): List<QuestionCard> {
        val db = dbHelper.readableDatabase
        val imagesByCard = mutableMapOf<Long, MutableList<CardImage>>()

        db.rawQuery(
            """
            SELECT ${AppDatabaseHelper.COL_ID},
                   ${AppDatabaseHelper.COL_CARD_ID},
                   ${AppDatabaseHelper.COL_FILE_PATH},
                   ${AppDatabaseHelper.COL_SORT_ORDER},
                   ${AppDatabaseHelper.COL_CREATED_AT}
            FROM ${AppDatabaseHelper.TABLE_IMAGES}
            ORDER BY ${AppDatabaseHelper.COL_SORT_ORDER} ASC, ${AppDatabaseHelper.COL_ID} ASC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val img = CardImage(
                    id = cursor.getLong(0),
                    cardId = cursor.getLong(1),
                    filePath = cursor.getString(2),
                    sortOrder = cursor.getInt(3),
                    createdAt = cursor.getLong(4)
                )
                imagesByCard.getOrPut(img.cardId) { mutableListOf() }.add(img)
            }
        }

        val result = mutableListOf<QuestionCard>()
        db.rawQuery(
            """
            SELECT ${AppDatabaseHelper.COL_ID},
                   ${AppDatabaseHelper.COL_NUMBER},
                   ${AppDatabaseHelper.COL_FOLDER},
                   ${AppDatabaseHelper.COL_NOTE},
                   ${AppDatabaseHelper.COL_REVIEW_COUNT},
                   ${AppDatabaseHelper.COL_CREATED_AT},
                   ${AppDatabaseHelper.COL_UPDATED_AT}
            FROM ${AppDatabaseHelper.TABLE_CARDS}
            ORDER BY ${AppDatabaseHelper.COL_NUMBER} DESC, ${AppDatabaseHelper.COL_ID} DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                result.add(
                    QuestionCard(
                        id = id,
                        number = cursor.getInt(1),
                        folder = CardFolder.fromDb(cursor.getString(2)),
                        note = cursor.getString(3) ?: "",
                        reviewCount = cursor.getInt(4),
                        createdAt = cursor.getLong(5),
                        updatedAt = cursor.getLong(6),
                        images = imagesByCard[id] ?: emptyList()
                    )
                )
            }
        }
        return result
    }

    suspend fun saveScreenshot(
        bitmap: Bitmap,
        startNewCard: Boolean,
        activeCardId: Long?
    ): CaptureResult = withContext(Dispatchers.IO) {
        val file = saveBitmapToFile(bitmap)
        try {
            val result = synchronized(dbLock) {
                val db = dbHelper.writableDatabase
                val now = System.currentTimeMillis()
                db.beginTransaction()
                try {
                    val targetCardId: Long
                    val targetCardNumber: Int

                    val existingNumber = if (!startNewCard && activeCardId != null) {
                        getCardNumberLocked(db, activeCardId)
                    } else {
                        null
                    }

                    if (existingNumber != null && activeCardId != null) {
                        targetCardId = activeCardId
                        targetCardNumber = existingNumber
                    } else {
                        targetCardNumber = getNextCardNumberLocked(db)
                        val cardValues = ContentValues().apply {
                            put(AppDatabaseHelper.COL_NUMBER, targetCardNumber)
                            put(AppDatabaseHelper.COL_FOLDER, CardFolder.HIGH.dbValue)
                            put(AppDatabaseHelper.COL_NOTE, "")
                            put(AppDatabaseHelper.COL_CREATED_AT, now)
                            put(AppDatabaseHelper.COL_UPDATED_AT, now)
                        }
                        targetCardId = db.insertOrThrow(AppDatabaseHelper.TABLE_CARDS, null, cardValues)
                    }

                    val nextOrder = getNextSortOrderLocked(db, targetCardId)
                    val imgValues = ContentValues().apply {
                        put(AppDatabaseHelper.COL_CARD_ID, targetCardId)
                        put(AppDatabaseHelper.COL_FILE_PATH, file.absolutePath)
                        put(AppDatabaseHelper.COL_SORT_ORDER, nextOrder)
                        put(AppDatabaseHelper.COL_CREATED_AT, now)
                    }
                    val imageId = db.insertOrThrow(AppDatabaseHelper.TABLE_IMAGES, null, imgValues)

                    db.update(
                        AppDatabaseHelper.TABLE_CARDS,
                        ContentValues().apply { put(AppDatabaseHelper.COL_UPDATED_AT, now) },
                        "${AppDatabaseHelper.COL_ID} = ?",
                        arrayOf(targetCardId.toString())
                    )

                    val count = getImageCountLocked(db, targetCardId)
                    db.setTransactionSuccessful()
                    CaptureResult(
                        cardId = targetCardId,
                        cardNumber = targetCardNumber,
                        imageId = imageId,
                        imageCount = count
                    )
                } finally {
                    db.endTransaction()
                }
            }
            refreshInMemory()
            result
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
    }

    suspend fun importUriToCard(cardId: Long, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val bitmap = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input)
        } ?: return@withContext false

        val file = try {
            saveBitmapToFile(bitmap)
        } finally {
            bitmap.recycle()
        }

        try {
            synchronized(dbLock) {
                val db = dbHelper.writableDatabase
                val exists = getCardNumberLocked(db, cardId) != null
                if (!exists) {
                    file.delete()
                    return@withContext false
                }
                val now = System.currentTimeMillis()
                val nextOrder = getNextSortOrderLocked(db, cardId)
                val imgValues = ContentValues().apply {
                    put(AppDatabaseHelper.COL_CARD_ID, cardId)
                    put(AppDatabaseHelper.COL_FILE_PATH, file.absolutePath)
                    put(AppDatabaseHelper.COL_SORT_ORDER, nextOrder)
                    put(AppDatabaseHelper.COL_CREATED_AT, now)
                }
                db.insertOrThrow(AppDatabaseHelper.TABLE_IMAGES, null, imgValues)
                db.update(
                    AppDatabaseHelper.TABLE_CARDS,
                    ContentValues().apply { put(AppDatabaseHelper.COL_UPDATED_AT, now) },
                    "${AppDatabaseHelper.COL_ID} = ?",
                    arrayOf(cardId.toString())
                )
            }
            refreshInMemory()
            true
        } catch (_: Throwable) {
            file.delete()
            false
        }
    }

    suspend fun setCardFolder(cardId: Long, folder: CardFolder) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(AppDatabaseHelper.COL_FOLDER, folder.dbValue)
                put(AppDatabaseHelper.COL_UPDATED_AT, System.currentTimeMillis())
            }
            db.update(
                AppDatabaseHelper.TABLE_CARDS,
                values,
                "${AppDatabaseHelper.COL_ID} = ?",
                arrayOf(cardId.toString())
            )
        }
        refreshInMemory()
    }

    suspend fun updateCardNote(cardId: Long, note: String) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(AppDatabaseHelper.COL_NOTE, note.trim())
                put(AppDatabaseHelper.COL_UPDATED_AT, System.currentTimeMillis())
            }
            db.update(
                AppDatabaseHelper.TABLE_CARDS,
                values,
                "${AppDatabaseHelper.COL_ID} = ?",
                arrayOf(cardId.toString())
            )
        }
        refreshInMemory()
    }

    suspend fun incrementReviewCount(cardId: Long) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.execSQL(
                "UPDATE ${AppDatabaseHelper.TABLE_CARDS} SET ${AppDatabaseHelper.COL_REVIEW_COUNT} = ${AppDatabaseHelper.COL_REVIEW_COUNT} + 1 WHERE ${AppDatabaseHelper.COL_ID} = ?",
                arrayOf(cardId)
            )
        }
        refreshInMemory()
    }

    suspend fun resetReviewCount(cardId: Long) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.execSQL(
                "UPDATE ${AppDatabaseHelper.TABLE_CARDS} SET ${AppDatabaseHelper.COL_REVIEW_COUNT} = 0 WHERE ${AppDatabaseHelper.COL_ID} = ?",
                arrayOf(cardId)
            )
        }
        refreshInMemory()
    }

    suspend fun resetAllReviewCounts() = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.execSQL(
                "UPDATE ${AppDatabaseHelper.TABLE_CARDS} SET ${AppDatabaseHelper.COL_REVIEW_COUNT} = 0"
            )
        }
        refreshInMemory()
    }

    suspend fun deleteCard(cardId: Long) = withContext(Dispatchers.IO) {
        val pathsToDelete = synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val paths = mutableListOf<String>()
            db.rawQuery(
                "SELECT ${AppDatabaseHelper.COL_FILE_PATH} FROM ${AppDatabaseHelper.TABLE_IMAGES} WHERE ${AppDatabaseHelper.COL_CARD_ID} = ?",
                arrayOf(cardId.toString())
            ).use { cursor ->
                while (cursor.moveToNext()) paths.add(cursor.getString(0))
            }
            db.delete(
                AppDatabaseHelper.TABLE_CARDS,
                "${AppDatabaseHelper.COL_ID} = ?",
                arrayOf(cardId.toString())
            )
            paths
        }
        pathsToDelete.forEach { File(it).delete() }
        refreshInMemory()
    }

    /**
     * Deletes a single screenshot. Returns true if the parent card still has images,
     * or false if the parent card became empty and was also removed.
     */
    suspend fun deleteImage(imageId: Long): Boolean = withContext(Dispatchers.IO) {
        var filePath: String? = null
        var cardStillExists = true

        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                var cardId: Long? = null
                db.rawQuery(
                    "SELECT ${AppDatabaseHelper.COL_CARD_ID}, ${AppDatabaseHelper.COL_FILE_PATH} FROM ${AppDatabaseHelper.TABLE_IMAGES} WHERE ${AppDatabaseHelper.COL_ID} = ?",
                    arrayOf(imageId.toString())
                ).use { cursor ->
                    if (cursor.moveToFirst()) {
                        cardId = cursor.getLong(0)
                        filePath = cursor.getString(1)
                    }
                }
                if (cardId != null) {
                    db.delete(
                        AppDatabaseHelper.TABLE_IMAGES,
                        "${AppDatabaseHelper.COL_ID} = ?",
                        arrayOf(imageId.toString())
                    )
                    val remaining = getImageCountLocked(db, cardId!!)
                    if (remaining == 0) {
                        db.delete(
                            AppDatabaseHelper.TABLE_CARDS,
                            "${AppDatabaseHelper.COL_ID} = ?",
                            arrayOf(cardId.toString())
                        )
                        cardStillExists = false
                    } else {
                        db.update(
                            AppDatabaseHelper.TABLE_CARDS,
                            ContentValues().apply { put(AppDatabaseHelper.COL_UPDATED_AT, System.currentTimeMillis()) },
                            "${AppDatabaseHelper.COL_ID} = ?",
                            arrayOf(cardId.toString())
                        )
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

        filePath?.let { File(it).delete() }
        refreshInMemory()
        cardStillExists
    }

    /**
     * Moves one screenshot to another card. Returns true if source card still exists.
     */
    suspend fun moveImageToCard(imageId: Long, targetCardId: Long): Boolean =
        withContext(Dispatchers.IO) {
            var sourceStillExists = true
            synchronized(dbLock) {
                val db = dbHelper.writableDatabase
                db.beginTransaction()
                try {
                    var sourceCardId: Long? = null
                    db.rawQuery(
                        "SELECT ${AppDatabaseHelper.COL_CARD_ID} FROM ${AppDatabaseHelper.TABLE_IMAGES} WHERE ${AppDatabaseHelper.COL_ID} = ?",
                        arrayOf(imageId.toString())
                    ).use { cursor ->
                        if (cursor.moveToFirst()) {
                            sourceCardId = cursor.getLong(0)
                        }
                    }

                    if (sourceCardId != null && sourceCardId != targetCardId &&
                        getCardNumberLocked(db, targetCardId) != null
                    ) {
                        val nextOrder = getNextSortOrderLocked(db, targetCardId)
                        val now = System.currentTimeMillis()
                        db.update(
                            AppDatabaseHelper.TABLE_IMAGES,
                            ContentValues().apply {
                                put(AppDatabaseHelper.COL_CARD_ID, targetCardId)
                                put(AppDatabaseHelper.COL_SORT_ORDER, nextOrder)
                            },
                            "${AppDatabaseHelper.COL_ID} = ?",
                            arrayOf(imageId.toString())
                        )
                        db.update(
                            AppDatabaseHelper.TABLE_CARDS,
                            ContentValues().apply { put(AppDatabaseHelper.COL_UPDATED_AT, now) },
                            "${AppDatabaseHelper.COL_ID} = ?",
                            arrayOf(targetCardId.toString())
                        )

                        val remaining = getImageCountLocked(db, sourceCardId!!)
                        if (remaining == 0) {
                            db.delete(
                                AppDatabaseHelper.TABLE_CARDS,
                                "${AppDatabaseHelper.COL_ID} = ?",
                                arrayOf(sourceCardId.toString())
                            )
                            sourceStillExists = false
                        } else {
                            db.update(
                                AppDatabaseHelper.TABLE_CARDS,
                                ContentValues().apply { put(AppDatabaseHelper.COL_UPDATED_AT, now) },
                                "${AppDatabaseHelper.COL_ID} = ?",
                                arrayOf(sourceCardId.toString())
                            )
                        }
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
            refreshInMemory()
            sourceStillExists
        }

    /**
     * Merges sourceCardId into targetCardId (images from source are appended to target).
     */
    suspend fun mergeCards(sourceCardId: Long, targetCardId: Long) = withContext(Dispatchers.IO) {
        if (sourceCardId == targetCardId) return@withContext
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                val sourceExists = getCardNumberLocked(db, sourceCardId) != null
                val targetExists = getCardNumberLocked(db, targetCardId) != null
                if (!sourceExists || !targetExists) return@withContext

                val sourceNote = getCardNoteLocked(db, sourceCardId)
                val targetNote = getCardNoteLocked(db, targetCardId)
                val sourceReview = getCardReviewCountLocked(db, sourceCardId)
                val targetReview = getCardReviewCountLocked(db, targetCardId)

                val sourceImageIds = mutableListOf<Long>()
                db.rawQuery(
                    """
                    SELECT ${AppDatabaseHelper.COL_ID}
                    FROM ${AppDatabaseHelper.TABLE_IMAGES}
                    WHERE ${AppDatabaseHelper.COL_CARD_ID} = ?
                    ORDER BY ${AppDatabaseHelper.COL_SORT_ORDER} ASC, ${AppDatabaseHelper.COL_ID} ASC
                    """.trimIndent(),
                    arrayOf(sourceCardId.toString())
                ).use { cursor ->
                    while (cursor.moveToNext()) sourceImageIds.add(cursor.getLong(0))
                }

                var nextOrder = getNextSortOrderLocked(db, targetCardId)
                for (imgId in sourceImageIds) {
                    db.update(
                        AppDatabaseHelper.TABLE_IMAGES,
                        ContentValues().apply {
                            put(AppDatabaseHelper.COL_CARD_ID, targetCardId)
                            put(AppDatabaseHelper.COL_SORT_ORDER, nextOrder++)
                        },
                        "${AppDatabaseHelper.COL_ID} = ?",
                        arrayOf(imgId.toString())
                    )
                }

                val mergedNote = listOf(targetNote.trim(), sourceNote.trim())
                    .filter { it.isNotEmpty() }
                    .joinToString("\n")

                db.update(
                    AppDatabaseHelper.TABLE_CARDS,
                    ContentValues().apply {
                        put(AppDatabaseHelper.COL_NOTE, mergedNote)
                        put(AppDatabaseHelper.COL_REVIEW_COUNT, maxOf(targetReview, sourceReview))
                        put(AppDatabaseHelper.COL_UPDATED_AT, System.currentTimeMillis())
                    },
                    "${AppDatabaseHelper.COL_ID} = ?",
                    arrayOf(targetCardId.toString())
                )

                db.delete(
                    AppDatabaseHelper.TABLE_CARDS,
                    "${AppDatabaseHelper.COL_ID} = ?",
                    arrayOf(sourceCardId.toString())
                )

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        refreshInMemory()
    }

    suspend fun getCardSummary(cardId: Long): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val db = dbHelper.readableDatabase
            val number = getCardNumberLocked(db, cardId) ?: return@withContext null
            val count = getImageCountLocked(db, cardId)
            number to count
        }
    }

    private fun saveBitmapToFile(bitmap: Bitmap): File {
        val ext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "webp" else "jpg"
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.JPEG
        }
        val file = File(screenshotsDir, "${UUID.randomUUID()}.$ext")
        FileOutputStream(file).use { out ->
            bitmap.compress(format, 88, out)
        }
        return file
    }

    private fun getCardNumberLocked(db: android.database.sqlite.SQLiteDatabase, cardId: Long): Int? {
        db.rawQuery(
            "SELECT ${AppDatabaseHelper.COL_NUMBER} FROM ${AppDatabaseHelper.TABLE_CARDS} WHERE ${AppDatabaseHelper.COL_ID} = ?",
            arrayOf(cardId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else null
        }
    }

    private fun getCardNoteLocked(db: android.database.sqlite.SQLiteDatabase, cardId: Long): String {
        db.rawQuery(
            "SELECT ${AppDatabaseHelper.COL_NOTE} FROM ${AppDatabaseHelper.TABLE_CARDS} WHERE ${AppDatabaseHelper.COL_ID} = ?",
            arrayOf(cardId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) ?: "" else ""
        }
    }

    private fun getCardReviewCountLocked(db: android.database.sqlite.SQLiteDatabase, cardId: Long): Int {
        db.rawQuery(
            "SELECT ${AppDatabaseHelper.COL_REVIEW_COUNT} FROM ${AppDatabaseHelper.TABLE_CARDS} WHERE ${AppDatabaseHelper.COL_ID} = ?",
            arrayOf(cardId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun getNextCardNumberLocked(db: android.database.sqlite.SQLiteDatabase): Int {
        db.rawQuery(
            "SELECT COALESCE(MAX(${AppDatabaseHelper.COL_NUMBER}), 0) + 1 FROM ${AppDatabaseHelper.TABLE_CARDS}",
            null
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 1
        }
    }

    private fun getNextSortOrderLocked(db: android.database.sqlite.SQLiteDatabase, cardId: Long): Int {
        db.rawQuery(
            "SELECT COALESCE(MAX(${AppDatabaseHelper.COL_SORT_ORDER}), -1) + 1 FROM ${AppDatabaseHelper.TABLE_IMAGES} WHERE ${AppDatabaseHelper.COL_CARD_ID} = ?",
            arrayOf(cardId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun getImageCountLocked(db: android.database.sqlite.SQLiteDatabase, cardId: Long): Int {
        db.rawQuery(
            "SELECT COUNT(*) FROM ${AppDatabaseHelper.TABLE_IMAGES} WHERE ${AppDatabaseHelper.COL_CARD_ID} = ?",
            arrayOf(cardId.toString())
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }
}
