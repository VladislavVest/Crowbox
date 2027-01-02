package com.vladislavvest.crowbox.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cards", indices = [Index("category"), Index("mediaId")])
data class Card(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long = 0,
    val imageUri: String = "",
    val takenAt: Long = System.currentTimeMillis(),
    val category: String = Category.OTHER.name,
    val title: String = "",
    val summary: String = "",
    val action: String = "",
    val details: String = "",
    val link: String = "",
    val done: Boolean = false,
    val ocrText: String = "",
    /** ai — разобрал ИИ, rules — по правилам, folder — папку выбрал человек, manual — человек правил надписи */
    val source: String = "rules",
    val createdAt: Long = System.currentTimeMillis(),
    /** 2 — новая, категорию ещё не открывали; 1 — категорию открыли, карточку ещё нет; 0 — просмотрена. */
    @ColumnInfo(defaultValue = "0") val fresh: Int = 0,
    /** Присланный документ: имя файла внутри filesDir/docs/<папка>/. Пусто — это скрин, текст или ссылка. */
    @ColumnInfo(defaultValue = "") val file: String = "",
    /** «Зачем сохранено»: заметка человека своими словами. Ворон и ИИ её не меняют. */
    @ColumnInfo(defaultValue = "") val why: String = "",
    /** Когда в разборе смахиванием решили оставить (0 — ещё не решали). */
    @ColumnInfo(defaultValue = "0") val sorted: Long = 0,
) {
    companion object {
        /** Источник «ворон уверен»: подписка или документ понятного вида, ИИ их сам не перекладывает. */
        const val SURE = "sure"
    }

    /** Папку выбрал человек: ворон её не меняет. */
    val folderByHand: Boolean get() = source == "manual" || source == "folder"

    /** Источник после того, как человек сам сменил папку (надписи при этом остаются за вороном). */
    fun movedByHand(): String = if (source == "manual") "manual" else "folder"

    /**
     * Название писал человек: ворон его не трогает никогда.
     * У старых карточок «manual» значило и смену папки, поэтому название, взятое прямо со скрина,
     * считаем не своим, если человек не ставил его образцом.
     */
    fun titleByHand(ownTitles: Collection<String>): Boolean {
        if (source != "manual") return false
        val t = title.trim()
        if (ownTitles.any { it.trim().equals(t, true) }) return true
        val norm = { x: String -> x.lowercase().replace('ё', 'е').replace(Regex("\\s+"), " ").trim() }
        if (t.isBlank()) return true
        // длинную фразу из слов со скрина составил ИИ: «престуинике» он прочитал как «преступнике», и дословно её на скрине нет
        val phrase = t.split(Regex("\\s+")).size >= 4 && com.vladislavvest.crowbox.ai.RewriteCheck.groundedShare(t, ocrText) >= 0.7
        return !phrase && !norm(ocrText).contains(norm(t))
    }
}

/** Поисковый индекс по карточкам: ищет мгновенно даже по тысячам скринов. Обновляется сам. */
@androidx.room.Fts4(contentEntity = Card::class, tokenizer = androidx.room.FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "cards_fts")
data class CardFts(
    val title: String,
    val summary: String,
    val details: String,
    val ocrText: String,
)

/** Категория: встроенная или созданная самим человеком. */
@Entity(tableName = "categories")
data class Cat(
    @PrimaryKey val key: String,
    val title: String,
    val emoji: String,
    val action: String,
    val sort: Int,
    val builtin: Boolean,
    /** Слова-подсказки для своей категории (через запятую): «steam, playstation, прохождение». */
    @ColumnInfo(defaultValue = "") val words: String = "",
) {
    companion object {
        val OTHER = from(Category.OTHER)
        fun from(c: Category) = Cat(c.name, c.title, c.emoji, c.defaultAction, c.ordinal, true)
    }
}

/** Скриншоты, которые уже разобраны (чтобы удалённая карточка не появлялась снова). */
@Entity(tableName = "processed")
data class Processed(@PrimaryKey val mediaId: Long)

data class CategoryCount(val category: String, val total: Int, val todo: Int, val fresh: Int)

@Dao
interface CardDao {
    @Query("SELECT * FROM cards ORDER BY takenAt DESC")
    fun all(): Flow<List<Card>>

    @Query("SELECT * FROM cards")
    suspend fun allOnce(): List<Card>

    /** Карточки, сделанные по правилам, которые ИИ ещё может уточнить. */
    @Query("SELECT * FROM cards WHERE source = 'rules' AND ocrText != '' ORDER BY takenAt DESC")
    suspend fun pendingAi(): List<Card>

    @Query("SELECT COUNT(*) FROM cards WHERE source = 'rules' AND ocrText != ''")
    fun pendingAiCount(): Flow<Int>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun byIdOnce(id: Long): Card?

    @Query("SELECT * FROM cards WHERE category = :cat ORDER BY takenAt DESC")
    fun byCategory(cat: String): Flow<List<Card>>

    @Query(
        "SELECT * FROM cards WHERE title LIKE '%' || :q || '%' OR summary LIKE '%' || :q || '%' " +
            "OR details LIKE '%' || :q || '%' OR ocrText LIKE '%' || :q || '%' ORDER BY takenAt DESC"
    )
    fun search(q: String): Flow<List<Card>>

    @Query("SELECT category, COUNT(*) AS total, SUM(CASE WHEN done = 0 THEN 1 ELSE 0 END) AS todo, SUM(CASE WHEN fresh = 2 THEN 1 ELSE 0 END) AS fresh FROM cards GROUP BY category")
    fun counts(): Flow<List<CategoryCount>>

    @Query("SELECT * FROM cards WHERE id = :id")
    fun byId(id: Long): Flow<Card?>

    @Insert
    suspend fun insert(card: Card): Long

    @Update
    suspend fun update(card: Card)

    @Delete
    suspend fun delete(card: Card)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun restore(card: Card)

    @Query("UPDATE cards SET fresh = 1 WHERE category = :cat AND fresh = 2")
    suspend fun categoryOpened(cat: String)

    @Query("UPDATE cards SET fresh = 0 WHERE id = :id")
    suspend fun cardOpened(id: Long)

    @Query("UPDATE cards SET why = :why WHERE id = :id")
    suspend fun setWhy(id: Long, why: String)

    /** Разбор смахиванием: карточку оставили (или передумали, тогда [at] = 0). */
    @Query("UPDATE cards SET sorted = :at, fresh = :fresh WHERE id = :id")
    suspend fun setSorted(id: Long, at: Long, fresh: Int)

    /** Пройтись по оставленным карточкам ещё раз. */
    @Query("UPDATE cards SET sorted = 0")
    suspend fun forgetSorted()

    @Query("UPDATE cards SET fresh = 1 WHERE fresh = 2 AND category NOT IN (SELECT `key` FROM categories)")
    suspend fun orphanOpened()

    @Query("SELECT * FROM categories ORDER BY sort, title")
    fun categories(): Flow<List<Cat>>

    @Query("SELECT * FROM categories ORDER BY sort, title")
    suspend fun categoriesOnce(): List<Cat>

    @Query("SELECT category, COUNT(*) AS total, SUM(CASE WHEN done = 0 THEN 1 ELSE 0 END) AS todo, SUM(CASE WHEN fresh = 2 THEN 1 ELSE 0 END) AS fresh FROM cards GROUP BY category")
    suspend fun countsOnce(): List<CategoryCount>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCategory(cat: Cat)

    @Query("DELETE FROM categories WHERE `key` = :key")
    suspend fun deleteCategory(key: String)

    @Query("UPDATE cards SET category = :to WHERE category = :from")
    suspend fun moveCards(from: String, to: String)

    /** Переложить всё из папки в другую по выбору человека: ИИ эти карточки потом не двигает. */
    @Query("UPDATE cards SET category = :to, source = CASE WHEN source = 'manual' THEN 'manual' ELSE 'folder' END WHERE category = :from")
    suspend fun moveCardsByHand(from: String, to: String)

    @Query("UPDATE categories SET sort = :sort WHERE `key` = :key")
    suspend fun setSort(key: String, sort: Int)

    /** Новый порядок папок одним разом, чтобы экран не мигал промежуточными. */
    @androidx.room.Transaction
    suspend fun saveOrder(keys: List<String>) = keys.forEachIndexed { i, k -> setSort(k, i) }

    @Query("SELECT COALESCE(MAX(sort), 0) FROM categories")
    suspend fun maxSort(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markProcessed(p: Processed)

    @Query("DELETE FROM cards")
    suspend fun deleteAllCards()

    @Query("DELETE FROM processed")
    suspend fun forgetProcessed()

    /** Карточки по поисковому индексу. [match] — запрос вида «слово* слово*». */
    @Query("SELECT rowid FROM cards_fts WHERE cards_fts MATCH :match LIMIT :limit")
    suspend fun ftsIds(match: String, limit: Int = 500): List<Long>

    @Query("SELECT * FROM cards WHERE id IN (:ids)")
    suspend fun byIds(ids: List<Long>): List<Card>

    @Query("SELECT EXISTS(SELECT 1 FROM processed WHERE mediaId = :id)")
    suspend fun isProcessed(id: Long): Boolean
}

@Database(entities = [Card::class, Processed::class, Cat::class, CardFts::class], version = 7, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun cards(): CardDao

    companion object {
        private const val CREATE_CATEGORIES =
            "CREATE TABLE IF NOT EXISTS `categories` (`key` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`emoji` TEXT NOT NULL, `action` TEXT NOT NULL, `sort` INTEGER NOT NULL, " +
                "`builtin` INTEGER NOT NULL, PRIMARY KEY(`key`))"

        private fun seed(db: SupportSQLiteDatabase) {
            Category.entries.forEach { c ->
                db.execSQL(
                    "INSERT OR IGNORE INTO categories (`key`, title, emoji, action, sort, builtin) VALUES (?, ?, ?, ?, ?, 1)",
                    arrayOf<Any>(c.name, c.title, c.emoji, c.defaultAction, c.ordinal),
                )
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_CATEGORIES)
                seed(db)
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN fresh INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE categories ADD COLUMN words TEXT NOT NULL DEFAULT ''")
            }
        }

        /** 0.1.25: поисковый индекс. Карточки не меняются, индекс строится из них. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `cards_fts` USING FTS4(`title` TEXT NOT NULL, `summary` TEXT NOT NULL, `details` TEXT NOT NULL, `ocrText` TEXT NOT NULL, tokenize=unicode61, content=`cards`)")
                db.execSQL("INSERT INTO cards_fts(cards_fts) VALUES('rebuild')")
                // триггеры, которые обновляют индекс, Room создаёт сам при каждом открытии базы
            }
        }

        /** 0.2.4: карточки из файлов (PDF, Word, Excel). */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN file TEXT NOT NULL DEFAULT ''")
            }
        }

        /** 0.2.6: заметка «Зачем сохранено» и разбор смахиванием. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN why TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cards ADD COLUMN sorted INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun create(ctx: Context): AppDb =
            Room.databaseBuilder(ctx, AppDb::class.java, "crowbox.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) = seed(db)
                })
                .build()
    }
}
