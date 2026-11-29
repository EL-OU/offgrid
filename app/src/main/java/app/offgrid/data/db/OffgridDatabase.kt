package app.offgrid.data.db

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
    ],
    version = 1,
    exportSchema = true,
)
abstract class OffgridDatabase : RoomDatabase() {
    abstract fun contacts(): ContactDao
    abstract fun messages(): MessageDao
    abstract fun groups(): GroupDao
    abstract fun transfers(): TransferDao
    abstract fun packets(): PacketDao
    abstract fun sos(): SosDao

    companion object {
        /** Opens the SQLCipher-encrypted database. The passphrase is wrapped by the Android Keystore. */
        fun open(context: Context, passphrase: ByteArray): OffgridDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, OffgridDatabase::class.java, "offgrid.db")
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .build()
        }
    }
}
