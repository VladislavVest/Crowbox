package com.vladislavvest.crowbox.data

import android.content.Context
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
    /** ai — разобрал ИИ, rules — разобрано по правилам, manual — правил человек */
    val source: String = "rules",
    val createdAt: Long = System.currentTimeMillis(),
) {
    val cat: Category get() = Category.of(category)
}

/** Скриншоты, которые уже разобраны (чтобы удалённая карточка не появлялась снова). */
@Entity(tableName = "processed")
data class Processed(@PrimaryKey val mediaId: Long)

data class CategoryCount(val category: String, val total: Int, val todo: Int)

@Dao
interface CardDao {
    @Query("SELECT * FROM cards ORDER BY takenAt DESC")
    fun all(): Flow<List<Card>>

    @Query("SELECT * FROM cards WHERE category = :cat ORDER BY takenAt DESC")
    fun byCategory(cat: String): Flow<List<Card>>

    @Query(
        "SELECT * FROM cards WHERE title LIKE '%' || :q || '%' OR summary LIKE '%' || :q || '%' " +
            "OR details LIKE '%' || :q || '%' OR ocrText LIKE '%' || :q || '%' ORDER BY takenAt DESC"
    )
    fun search(q: String): Flow<List<Card>>

    @Query("SELECT category, COUNT(*) AS total, SUM(CASE WHEN done = 0 THEN 1 ELSE 0 END) AS todo FROM cards GROUP BY category")
    fun counts(): Flow<List<CategoryCount>>

    @Query("SELECT * FROM cards WHERE id = :id")
    fun byId(id: Long): Flow<Card?>

    @Insert
    suspend fun insert(card: Card): Long

    @Update
    suspend fun update(card: Card)

    @Delete
    suspend fun delete(card: Card)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markProcessed(p: Processed)

    @Query("SELECT EXISTS(SELECT 1 FROM processed WHERE mediaId = :id)")
    suspend fun isProcessed(id: Long): Boolean
}

@Database(entities = [Card::class, Processed::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun cards(): CardDao

    companion object {
        fun create(ctx: Context): AppDb =
            Room.databaseBuilder(ctx, AppDb::class.java, "crowbox.db").build()
    }
}
