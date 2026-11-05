package org.osb.scanner.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanDao {

    @Query("SELECT * FROM scan_results")
    fun observeAll(): Flow<List<ScanEntity>>

    @Query("SELECT packageName, lastUpdateTime, catalogVersion FROM scan_results")
    suspend fun fingerprints(): List<ScanFingerprint>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: ScanEntity)

    @Query("DELETE FROM scan_results WHERE packageName = :packageName")
    suspend fun delete(packageName: String)
}
