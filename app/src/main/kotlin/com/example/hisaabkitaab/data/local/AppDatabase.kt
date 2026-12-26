package com.example.hisaabkitaab.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [AccountEntity::class, CategoryEntity::class, EntryEntity::class, PostingEntity::class, BudgetEntity::class, CaptureDraftEntity::class,
        ReconciliationEntity::class, FundEntity::class, FundAllocationEntity::class, PlanSettingEntity::class,
        RecurringEntity::class, OccurrenceEntity::class, DueReminderEntity::class, RuleEntity::class,
        EventGroupEntity::class, EventLinkEntity::class, PeriodCloseEntity::class,
        ReceiptEntity::class, BrokerPlanEntity::class, BrokerValueEntity::class, DebtTermsEntity::class, DebtPaymentEntity::class],
    version = 12, exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11), AutoMigration(from = 11, to = 12)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao
    abstract fun data(): DataDao
    abstract fun capture(): CaptureDao
    abstract fun manage(): ManageDao
    abstract fun people(): PeopleDao
    abstract fun funds(): FundDao
    abstract fun recurring(): RecurringDao
    abstract fun rules(): RuleDao
    abstract fun events(): EventDao
    abstract fun extras(): ExtrasDao

    companion object {
        const val NAME = "ledger.db"

        /** No destructive fallback: a failed migration must surface, never erase financial records. */
        fun open(context: Context, key: ByteArray, name: String = NAME): AppDatabase {
            require(key.size == 32)
            System.loadLibrary("sqlcipher")
            // SQLCipher raw-key syntax: the key is already 256 random bits, so passphrase stretching
            // would only slow down every connection.
            val rawKey = key.joinToString("", "x'", "'") { "%02x".format(it) }.toByteArray(Charsets.US_ASCII)
            return Room.databaseBuilder(context, AppDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(rawKey))
                .build()
        }
    }
}
