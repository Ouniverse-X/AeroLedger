package cn.edu.buaa.ledger.lab

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao interface LabDao {
    @Query("SELECT * FROM lab_scenarios WHERE dataset=:dataset ORDER BY rowid DESC") fun scenarios(dataset: String): Flow<List<LabScenario>>
    @Query("SELECT * FROM lab_memories WHERE dataset=:dataset ORDER BY date, id") fun memories(dataset: String): Flow<List<LabMemory>>
    @Query("SELECT * FROM lab_echoes WHERE dataset=:dataset ORDER BY dueAt DESC") fun echoes(dataset: String): Flow<List<LabEcho>>
    @Query("SELECT * FROM lab_wishes WHERE dataset=:dataset ORDER BY createdAt DESC") fun wishes(dataset: String): Flow<List<LabWish>>
    @Query("SELECT * FROM lab_resolutions WHERE dataset=:dataset") fun resolutions(dataset: String): Flow<List<LabResolution>>
    @Query("SELECT * FROM lab_settings") fun settings(): Flow<List<LabSetting>>
    @Query("SELECT * FROM lab_demo_entries ORDER BY date DESC") fun demoEntries(): Flow<List<LabDemoEntry>>
    @Query("SELECT * FROM lab_settings WHERE `key`=:key") suspend fun setting(key: String): LabSetting?
    @Query("DELETE FROM lab_settings WHERE `key`=:key") suspend fun deleteSetting(key: String)
    @Query("SELECT * FROM lab_wishes WHERE id=:id") suspend fun wish(id: String): LabWish?
    @Query("SELECT * FROM lab_scenarios WHERE id=:id") suspend fun scenario(id: String): LabScenario?
    @Query("SELECT * FROM lab_memories WHERE id=:id") suspend fun memory(id: String): LabMemory?
    @Query("SELECT * FROM lab_echoes WHERE id=:id") suspend fun echo(id: String): LabEcho?
    @Query("SELECT * FROM lab_demo_entries WHERE id=:id") suspend fun demoEntry(id: String): LabDemoEntry?
    @Query("SELECT * FROM lab_echoes WHERE dataset=:dataset AND entryId=:entryId LIMIT 1") suspend fun echo(dataset: String, entryId: String): LabEcho?
    @Upsert suspend fun scenario(item: LabScenario)
    @Upsert suspend fun memory(item: LabMemory)
    @Upsert suspend fun echo(item: LabEcho)
    @Upsert suspend fun wish(item: LabWish)
    @Upsert suspend fun resolution(item: LabResolution)
    @Upsert suspend fun setting(item: LabSetting)
    @Upsert suspend fun demoEntry(item: LabDemoEntry)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertDemoEntry(item: LabDemoEntry): Long
    @Query("DELETE FROM lab_scenarios WHERE id=:id AND dataset=:dataset") suspend fun deleteScenario(id: String, dataset: String)
    @Query("DELETE FROM lab_memories WHERE id=:id AND dataset=:dataset") suspend fun deleteMemory(id: String, dataset: String)
}

@Database(entities = [LabScenario::class, LabMemory::class, LabEcho::class, LabWish::class,
    LabResolution::class, LabSetting::class, LabDemoEntry::class], version = 1, exportSchema = true)
abstract class LabDatabase : RoomDatabase() { abstract fun lab(): LabDao }
