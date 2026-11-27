package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.RecordingEntity
import com.example.data.model.SongEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface KaraokeDao {

    @Query("SELECT * FROM songs ORDER BY lastSungAt DESC, createdAt DESC")
    fun observeAllSongs(): Flow<List<SongEntity>>

    @Query(
        """
        SELECT * FROM songs
        WHERE title LIKE '%' || :query || '%'
           OR artist LIKE '%' || :query || '%'
           OR language LIKE '%' || :query || '%'
        ORDER BY lastSungAt DESC, createdAt DESC
        """
    )
    fun searchSongs(query: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE id = :songId LIMIT 1")
    fun observeSong(songId: String): Flow<SongEntity?>

    @Query("SELECT * FROM songs WHERE id = :songId LIMIT 1")
    suspend fun getSongById(songId: String): SongEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSong(song: SongEntity)

    @Update
    suspend fun updateSong(song: SongEntity)

    @Query("UPDATE songs SET lastSungAt = :timestamp WHERE id = :songId")
    suspend fun markSongSung(songId: String, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM songs WHERE id = :songId")
    suspend fun deleteSong(songId: String)

    @Query("SELECT * FROM recordings ORDER BY createdAt DESC")
    fun observeAllRecordings(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings WHERE id = :recordingId LIMIT 1")
    fun observeRecording(recordingId: String): Flow<RecordingEntity?>

    @Query("SELECT * FROM recordings WHERE id = :recordingId LIMIT 1")
    suspend fun getRecordingById(recordingId: String): RecordingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecording(recording: RecordingEntity)

    @Query("DELETE FROM recordings WHERE id = :recordingId")
    suspend fun deleteRecording(recordingId: String)
}
