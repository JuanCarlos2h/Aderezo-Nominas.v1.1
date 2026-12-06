package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [
    SalaryCategoryEntity::class,
    SeniorityBracketEntity::class,
    PayrollConceptEntity::class,
    CompanyConfigEntity::class,
  ],
  version = 2,
  exportSchema = false,
)
abstract class PayrollDatabase : RoomDatabase() {
  abstract fun payrollDao(): PayrollDao

  companion object {
    @Volatile
    private var INSTANCE: PayrollDatabase? = null

    fun getInstance(context: Context): PayrollDatabase {
      return INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          PayrollDatabase::class.java,
          "nominapro_local_tables.db",
        )
          .fallbackToDestructiveMigration(dropAllTables = true)
          .build()
          .also { INSTANCE = it }
      }
    }
  }
}
