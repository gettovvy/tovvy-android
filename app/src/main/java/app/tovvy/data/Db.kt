package app.tovvy.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

/** A redacted event waiting for upload. Small retry queue, not a second ledger: rows leave once accepted. */
@Entity(tableName = "pending_events")
data class PendingEvent(
    @PrimaryKey val clientEventId: String,
    val capturePath: String,
    val sourcePackage: String?,
    val sender: String?,
    val title: String,
    val body: String,
    val observedAtMs: Long,
    val createdAtMs: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
)

@Dao
interface PendingDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(e: PendingEvent): Long
    @Query("SELECT * FROM pending_events ORDER BY observedAtMs LIMIT :n") suspend fun oldest(n: Int): List<PendingEvent>
    @Query("DELETE FROM pending_events WHERE clientEventId IN (:ids)") suspend fun delete(ids: List<String>)
    @Query("UPDATE pending_events SET attempts = attempts + 1 WHERE clientEventId IN (:ids)") suspend fun bump(ids: List<String>)
    @Query("SELECT COUNT(*) FROM pending_events") suspend fun count(): Int
    @Query("DELETE FROM pending_events") suspend fun clear()
}

@Database(entities = [PendingEvent::class], version = 1, exportSchema = false)   // no shared schema file: CI variants raced on it
abstract class TovvyDb : RoomDatabase() {
    abstract fun pending(): PendingDao

    companion object {
        @Volatile private var inst: TovvyDb? = null
        fun get(ctx: Context): TovvyDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, TovvyDb::class.java, "tovvy.db").build().also { inst = it }
        }
    }
}
