package com.salman.screenshotsaver.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class AppDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_CARDS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_NUMBER INTEGER NOT NULL,
                $COL_FOLDER TEXT NOT NULL,
                $COL_NOTE TEXT NOT NULL DEFAULT '',
                $COL_REVIEW_COUNT INTEGER NOT NULL DEFAULT 0,
                $COL_CREATED_AT INTEGER NOT NULL,
                $COL_UPDATED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_IMAGES (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_CARD_ID INTEGER NOT NULL,
                $COL_FILE_PATH TEXT NOT NULL,
                $COL_SORT_ORDER INTEGER NOT NULL,
                $COL_CREATED_AT INTEGER NOT NULL,
                FOREIGN KEY($COL_CARD_ID) REFERENCES $TABLE_CARDS($COL_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_images_card_id ON $TABLE_IMAGES($COL_CARD_ID)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                "ALTER TABLE $TABLE_CARDS ADD COLUMN $COL_REVIEW_COUNT INTEGER NOT NULL DEFAULT 0"
            )
        }
    }

    companion object {
        const val DB_NAME = "screenshot_cards.db"
        const val DB_VERSION = 2

        const val TABLE_CARDS = "cards"
        const val TABLE_IMAGES = "card_images"

        const val COL_ID = "id"
        const val COL_NUMBER = "number"
        const val COL_FOLDER = "folder"
        const val COL_NOTE = "note"
        const val COL_REVIEW_COUNT = "review_count"
        const val COL_CREATED_AT = "created_at"
        const val COL_UPDATED_AT = "updated_at"

        const val COL_CARD_ID = "card_id"
        const val COL_FILE_PATH = "file_path"
        const val COL_SORT_ORDER = "sort_order"
    }
}
