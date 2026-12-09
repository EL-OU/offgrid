package app.echostone.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts WHERE nodeId = :id") suspend fun get(id: String): ContactEntity?
    @Query("SELECT * FROM contacts WHERE nodeId = :id") fun observe(id: String): Flow<ContactEntity?>
    @Query("SELECT * FROM contacts WHERE isContact = 1 AND blocked = 0 ORDER BY COALESCE(alias, displayName, nodeId)")
    fun observeContacts(): Flow<List<ContactEntity>>
    @Query("SELECT * FROM contacts") fun observeAll(): Flow<List<ContactEntity>>
    @Upsert suspend fun upsert(c: ContactEntity)
    @Query("UPDATE contacts SET isContact = 1 WHERE nodeId = :id") suspend fun accept(id: String)
    @Query("UPDATE contacts SET blocked = :blocked WHERE nodeId = :id") suspend fun setBlocked(id: String, blocked: Boolean)
    @Query("UPDATE contacts SET verified = :v WHERE nodeId = :id") suspend fun setVerified(id: String, v: Boolean)
    @Query("UPDATE contacts SET alias = :alias WHERE nodeId = :id") suspend fun setAlias(id: String, alias: String?)
}

data class ConversationRow(
    val conversationId: String,
    val lastText: String?,
    val lastKind: Int,
    val lastAt: Long,
    val lastOutgoing: Boolean,
    val lastStatus: Int,
    val unread: Int,
)

@Dao
interface MessageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(m: MessageEntity): Long
    @Query("SELECT * FROM messages WHERE conversationId = :cid ORDER BY createdAt ASC") fun observe(cid: String): Flow<List<MessageEntity>>
    @Query("SELECT * FROM messages WHERE id = :id") suspend fun get(id: String): MessageEntity?
    @Query("UPDATE messages SET status = :status WHERE id = :id AND status < :status AND status != 3") suspend fun advanceStatus(id: String, status: Int)
    @Query("UPDATE messages SET status = 3 WHERE id = :id AND status < 2") suspend fun markFailed(id: String)
    @Query("UPDATE messages SET read = 1 WHERE conversationId = :cid AND read = 0") suspend fun markRead(cid: String)
    @Query("DELETE FROM messages WHERE conversationId = :cid") suspend fun deleteConversation(cid: String)
    @Query(
        """
        SELECT m.conversationId AS conversationId, m.text AS lastText, m.kind AS lastKind, m.createdAt AS lastAt,
               m.outgoing AS lastOutgoing, m.status AS lastStatus,
               (SELECT COUNT(*) FROM messages u WHERE u.conversationId = m.conversationId AND u.read = 0 AND u.outgoing = 0) AS unread
        FROM messages m
        WHERE m.createdAt = (SELECT MAX(createdAt) FROM messages x WHERE x.conversationId = m.conversationId)
        GROUP BY m.conversationId
        ORDER BY m.createdAt DESC
        """,
    )
    fun observeConversations(): Flow<List<ConversationRow>>
}

@Dao
interface GroupDao {
    @Upsert suspend fun upsert(g: GroupEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addMembers(m: List<GroupMemberEntity>)
    @Query("SELECT * FROM groups WHERE groupId = :id") suspend fun get(id: String): GroupEntity?
    @Query("SELECT * FROM groups WHERE groupId = :id") fun observe(id: String): Flow<GroupEntity?>
    @Query("SELECT * FROM groups ORDER BY createdAt DESC") fun observeAll(): Flow<List<GroupEntity>>
    @Query("SELECT nodeId FROM group_members WHERE groupId = :id") suspend fun members(id: String): List<String>
    @Query("SELECT COUNT(*) FROM group_members WHERE groupId = :id") fun observeMemberCount(id: String): Flow<Int>
}

@Dao
interface TransferDao {
    @Upsert suspend fun upsert(t: TransferEntity)
    @Query("SELECT * FROM transfers WHERE transferId = :id") suspend fun get(id: String): TransferEntity?
    @Query("SELECT * FROM transfers ORDER BY createdAt DESC") fun observeAll(): Flow<List<TransferEntity>>
    @Query("SELECT * FROM transfers WHERE conversationId = :cid") fun observeForConversation(cid: String): Flow<List<TransferEntity>>
    @Query("UPDATE transfers SET bitmap = :bitmap, doneChunks = :done WHERE transferId = :id") suspend fun progress(id: String, bitmap: ByteArray, done: Int)
    @Query("UPDATE transfers SET status = :status WHERE transferId = :id") suspend fun setStatus(id: String, status: Int)
    @Query("UPDATE transfers SET doneChunks = doneChunks + 1 WHERE transferId = :id") suspend fun incrementDone(id: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addChunkPacket(c: ChunkPacketEntity)
    @Query("SELECT * FROM chunk_packets WHERE packetId = :pid") suspend fun chunkPacket(pid: String): ChunkPacketEntity?
    @Query("DELETE FROM chunk_packets WHERE packetId = :pid") suspend fun deleteChunkPacket(pid: String)
}

data class IdSize(val id: String, val size: Int)

@Dao
abstract class PacketDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertSeen(s: SeenEntity): Long
    @Query("SELECT EXISTS(SELECT 1 FROM seen WHERE id = :id)") abstract suspend fun isSeen(id: String): Boolean
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertAcked(a: AckedEntity)
    @Query("SELECT EXISTS(SELECT 1 FROM acked WHERE id = :id)") abstract suspend fun isAcked(id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertPacket(p: PacketEntity)
    @Query("DELETE FROM packets WHERE type = 1 AND src = :src") abstract suspend fun deleteAnnouncesFrom(src: String)
    @Transaction open suspend fun replaceAnnounce(p: PacketEntity) { deleteAnnouncesFrom(p.src); insertPacket(p) }
    @Query("SELECT bytes FROM packets WHERE id = :id") abstract suspend fun bytes(id: String): ByteArray?
    @Query("DELETE FROM packets WHERE id = :id") abstract suspend fun delete(id: String)
    @Query("SELECT id FROM packets WHERE expiresAt > :now ORDER BY priority DESC, createdAt DESC LIMIT :limit")
    abstract suspend fun inventory(now: Long, limit: Int): List<String>

    @Query("SELECT id FROM packets WHERE expiresAt <= :now AND own = 1 AND type = 2 AND id NOT IN (SELECT id FROM acked)")
    abstract suspend fun expiredOwnUnacked(now: Long): List<String>
    @Query("DELETE FROM packets WHERE expiresAt <= :now") abstract suspend fun deleteExpired(now: Long)
    @Query("DELETE FROM seen WHERE keepUntil <= :now") abstract suspend fun purgeSeen(now: Long)
    @Query("DELETE FROM acked WHERE keepUntil <= :now") abstract suspend fun purgeAcked(now: Long)

    @Query("SELECT COALESCE(SUM(size), 0) FROM packets") abstract suspend fun totalBytes(): Long
    @Query("SELECT COUNT(*) FROM packets") abstract fun observeCount(): Flow<Int>
    @Query("SELECT id, size FROM packets WHERE own = 0 ORDER BY priority ASC, createdAt ASC")
    abstract suspend fun evictionCandidates(): List<IdSize>
}

@Dao
interface SosDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(s: SosEntity): Long
    @Query("SELECT * FROM sos ORDER BY createdAt DESC") fun observeAll(): Flow<List<SosEntity>>
    @Query("SELECT COUNT(*) FROM sos WHERE dismissed = 0 AND outgoing = 0") fun observeActiveCount(): Flow<Int>
    @Query("UPDATE sos SET dismissed = 1 WHERE packetId = :id") suspend fun dismiss(id: String)
}

@Dao
interface FeatureDao {
    // reactions
    @Upsert suspend fun react(r: ReactionEntity)
    @Query("DELETE FROM reactions WHERE messageId = :mid AND nodeId = :nid") suspend fun unreact(mid: String, nid: String)
    @Query("SELECT * FROM reactions WHERE messageId IN (SELECT id FROM messages WHERE conversationId = :cid)") fun observeReactions(cid: String): Flow<List<ReactionEntity>>
    @Query("DELETE FROM messages WHERE id = :id") suspend fun deleteMessage(id: String)

    // polls
    @Upsert suspend fun upsertPoll(p: PollEntity)
    @Upsert suspend fun vote(v: VoteEntity)
    @Query("SELECT * FROM polls WHERE conversationId = :cid") fun observePolls(cid: String): Flow<List<PollEntity>>
    @Query("SELECT * FROM votes WHERE pollId IN (SELECT pollId FROM polls WHERE conversationId = :cid)") fun observeVotes(cid: String): Flow<List<VoteEntity>>

    // todos
    @Upsert suspend fun upsertTodo(t: TodoEntity)
    @Query("SELECT * FROM todos WHERE listId = :id") suspend fun todo(id: String): TodoEntity?
    @Query("SELECT * FROM todos WHERE conversationId = :cid") fun observeTodos(cid: String): Flow<List<TodoEntity>>

    // games
    @Upsert suspend fun upsertGame(g: GameEntity)
    @Query("SELECT * FROM games WHERE gameId = :id") suspend fun game(id: String): GameEntity?
    @Query("SELECT * FROM games WHERE conversationId = :cid") fun observeGames(cid: String): Flow<List<GameEntity>>

    // meet points & locations
    @Upsert suspend fun upsertMeet(m: MeetPointEntity)
    @Query("SELECT * FROM meet_points WHERE conversationId = :cid") fun observeMeets(cid: String): Flow<List<MeetPointEntity>>
    @Query("SELECT * FROM meet_points WHERE id = :id") fun observeMeet(id: String): Flow<MeetPointEntity?>
    @Query("SELECT * FROM meet_points ORDER BY createdAt DESC LIMIT 20") fun observeAllMeets(): Flow<List<MeetPointEntity>>
    @Upsert suspend fun upsertLocation(l: LocationEntity)
    @Query("SELECT * FROM locations WHERE at > :since ORDER BY at DESC") fun observeLocations(since: Long): Flow<List<LocationEntity>>

    // announcements
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun markRead(r: AnnouncementReadEntity)
    @Query("SELECT * FROM announcement_reads WHERE announcementId IN (SELECT refId FROM messages WHERE conversationId = :cid AND kind = 9)")
    fun observeReads(cid: String): Flow<List<AnnouncementReadEntity>>

    // per-conversation settings
    @Upsert suspend fun upsertSetting(s: ConversationSettingEntity)
    @Query("SELECT * FROM conv_settings WHERE conversationId = :cid") suspend fun setting(cid: String): ConversationSettingEntity?
    @Query("SELECT * FROM conv_settings WHERE conversationId = :cid") fun observeSetting(cid: String): Flow<ConversationSettingEntity?>
    @Query("SELECT * FROM conv_settings WHERE shareLocationUntil > :now") suspend fun activeLocationShares(now: Long): List<ConversationSettingEntity>
    @Query(
        """DELETE FROM messages WHERE EXISTS (SELECT 1 FROM conv_settings s WHERE s.conversationId = messages.conversationId
           AND s.disappearSeconds > 0 AND messages.kind != 10 AND messages.createdAt < :now - s.disappearSeconds * 1000)""",
    )
    suspend fun purgeDisappeared(now: Long): Int
}
