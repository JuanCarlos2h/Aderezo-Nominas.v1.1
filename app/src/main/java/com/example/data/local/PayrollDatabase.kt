package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    SalaryCategoryEntity::class,
    SeniorityBracketEntity::class,
    PayrollConceptEntity::class,
    CompanyConfigEntity::class,
  ],
  version = 3,
  exportSchema = false,
)
abstract class PayrollDatabase : RoomDatabase() {
  abstract fun payrollDao(): PayrollDao

  companion object {
    @Volatile
    private var INSTANCE: PayrollDatabase? = null

    private val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          "ALTER TABLE salary_categories ADD COLUMN hasAprilOctoberExtras INTEGER NOT NULL DEFAULT 0"
        )
        db.execSQL(
          "UPDATE salary_categories SET hasAprilOctoberExtras = 1 WHERE code = 'TN-MAE' OR code LIKE 'SB-%'"
        )
      }
    }

    fun getInstance(context: Context): PayrollDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          PayrollDatabase::class.java,
          "nominapro_local_tables.db",
        )
          .addMigrations(MIGRATION_2_3)
          .fallbackToDestructiveMigration(dropAllTables = true)
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
