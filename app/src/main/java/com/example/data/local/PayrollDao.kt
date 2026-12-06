package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PayrollDao {
  @Query("SELECT * FROM salary_categories ORDER BY tableYear ASC, regime ASC, sortOrder ASC, id ASC")
  fun observeCategories(): Flow<List<SalaryCategoryEntity>>

  @Query("SELECT * FROM salary_categories")
  suspend fun getAllCategoriesOnce(): List<SalaryCategoryEntity>

  @Query("SELECT * FROM salary_categories WHERE tableYear = :year AND regime = :regime ORDER BY sortOrder ASC, id ASC")
  suspend fun getCategoriesByYearAndRegime(year: Int, regime: String): List<SalaryCategoryEntity>

  @Query("SELECT COUNT(*) FROM salary_categories")
  suspend fun countCategories(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCategory(category: SalaryCategoryEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCategories(categories: List<SalaryCategoryEntity>)

  @Update
  suspend fun updateCategory(category: SalaryCategoryEntity)

  @Query("DELETE FROM salary_categories WHERE id = :id")
  suspend fun deleteCategoryById(id: Long)

  @Query("DELETE FROM salary_categories WHERE tableYear = :year AND regime = :regime")
  suspend fun deleteCategoriesByYearAndRegime(year: Int, regime: String)

  @Query("DELETE FROM salary_categories")
  suspend fun deleteAllCategories()

  @Query("SELECT * FROM seniority_brackets ORDER BY categoryId ASC, minYears ASC")
  fun observeSeniorityBrackets(): Flow<List<SeniorityBracketEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBracket(bracket: SeniorityBracketEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBrackets(brackets: List<SeniorityBracketEntity>)

  @Query("DELETE FROM seniority_brackets WHERE id = :id")
  suspend fun deleteBracketById(id: Long)

  @Query("DELETE FROM seniority_brackets WHERE categoryId = :categoryId")
  suspend fun deleteBracketsForCategory(categoryId: Long)

  @Query("DELETE FROM seniority_brackets")
  suspend fun deleteAllBrackets()

  @Query("SELECT * FROM payroll_concepts ORDER BY kind ASC, code ASC, id ASC")
  fun observeConcepts(): Flow<List<PayrollConceptEntity>>

  @Query("SELECT COUNT(*) FROM payroll_concepts")
  suspend fun countConcepts(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertConcept(concept: PayrollConceptEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertConcepts(concepts: List<PayrollConceptEntity>)

  @Update
  suspend fun updateConcept(concept: PayrollConceptEntity)

  @Query("DELETE FROM payroll_concepts WHERE id = :id")
  suspend fun deleteConceptById(id: Long)

  @Query("SELECT * FROM company_config WHERE id = 1 LIMIT 1")
  fun observeCompanyConfig(): Flow<CompanyConfigEntity?>

  @Query("SELECT COUNT(*) FROM company_config")
  suspend fun countCompanyConfig(): Int

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCompanyConfig(config: CompanyConfigEntity)
}
