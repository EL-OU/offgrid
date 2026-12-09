package app.echostone.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        ContactEntity::class, MessageEntity::class, GroupEntity::class, GroupMemberEntity::class,
        TransferEntity::class, ChunkPacketEntity::class, PacketEntity::class, SeenEntity::class,
        AckedEntity::class, SosEntity::class,
        ReactionEntity::class, PollEntity::class, VoteEntity::class, TodoEntity::class, GameEntity::class,
        MeetPointEntity::class, LocationEntity::class, AnnouncementReadEntity::class, ConversationSettingEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class EchoDatabase : RoomDatabase() {
    abstract fun contacts(): ContactDao
    abstract fun messages(): MessageDao
    abstract fun groups(): GroupDao
    abstract fun transfers(): TransferDao
    abstract fun packets(): PacketDao
    abstract fun sos(): SosDao
    abstract fun features(): FeatureDao

    companion object {
        /** Opens the SQLCipher-encrypted database. The passphrase is wrapped by the Android Keystore. */
        fun open(context: Context, passphrase: ByteArray): EchoDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, EchoDatabase::class.java, "echostone.db")
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                // Pre-1.0: schema changes reset local data. Replace with real migrations before public release.
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}
