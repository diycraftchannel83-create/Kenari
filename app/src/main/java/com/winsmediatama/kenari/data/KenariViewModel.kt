package com.winsmediatama.kenari.data

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.withTransaction
import android.net.Uri
import androidx.work.*
import com.winsmediatama.kenari.notifications.HatchReminderWorker
import kotlinx.coroutines.flow.first\nimport kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.TimeUnit

class KenariViewModel(application: Application) : AndroidViewModel(application) {
    private val db = Room.databaseBuilder(application, KenariDatabase::class.java, "kenari-tasik.db")
        .addMigrations(KenariDatabase.MIGRATION_1_2, KenariDatabase.MIGRATION_2_3, KenariDatabase.MIGRATION_3_4).build()
    private val repository = BirdRepository(db.birdDao())
    private val alarmDao = db.breedingAlarmDao()
    private val workManager = WorkManager.getInstance(application)
    val birds = repository.birds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val breedingAlarms = alarmDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    init { viewModelScope.launch { repository.seedDemoIfEmpty() } }

    fun exportBackup(uri: Uri, onResult: (Result<Unit>) -> Unit) {\n        viewModelScope.launch { runCatching { BackupManager.export(getApplication(), uri, repository.birds.first(), alarmDao.observeAll().first()) }.let(onResult) }\n    }\n\n    fun restoreBackup(uri: Uri, onResult: (Result<BackupManager.Restored>) -> Unit) {\n        viewModelScope.launch {\n            runCatching {\n                val restored = BackupManager.import(getApplication(), uri)\n                db.withTransaction { alarmDao.deleteAll(); db.birdDao().deleteAll(); db.birdDao().insertAll(restored.birds); alarmDao.insertAll(restored.alarms) }\n                restored.alarms.forEach { scheduleReminders(it) }\n                restored\n            }.let(onResult)\n        }\n    }\n\n    fun save(bird: BirdEntity, onResult: (Result<Long>) -> Unit) {
        viewModelScope.launch { onResult(repository.save(bird)) }
    }
    fun delete(bird: BirdEntity) { viewModelScope.launch { repository.delete(bird) } }

    fun saveBreedingAlarm(alarm: BreedingAlarmEntity, onResult: (Result<Long>) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val id = if (alarm.id == 0L) alarmDao.insert(alarm) else { alarmDao.update(alarm); alarm.id }
                scheduleReminders(alarm.copy(id = id))
                id
            }.fold({ onResult(Result.success(it)) }, { onResult(Result.failure(it)) })
        }
    }
    fun deleteBreedingAlarm(alarm: BreedingAlarmEntity) {
        viewModelScope.launch { cancelReminders(alarm.id); alarmDao.delete(alarm) }
    }
    private fun scheduleReminders(alarm: BreedingAlarmEntity) {
        cancelReminders(alarm.id)
        val hatchDate = alarm.eggDate + 14L * 24 * 60 * 60 * 1000
        scheduleOne(alarm.id, "day_before", hatchDate - 24L * 60 * 60 * 1000, "Besok telur kenari diprediksi menetas", "Besok adalah perkiraan hari menetas. Siapkan pemeriksaan telur.")
        scheduleOne(alarm.id, "hatch_day", hatchDate, "Hari ini perkiraan telur kenari menetas", "Hari H penetasan. Periksa telur dan kondisi indukan.")
    }
    private fun scheduleOne(id: Long, event: String, dateMillis: Long, title: String, detail: String) {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = dateMillis
            set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= System.currentTimeMillis()) return
        val delay = calendar.timeInMillis - System.currentTimeMillis()
        val request = OneTimeWorkRequestBuilder<HatchReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("event" to event, "title" to title, "detail" to detail, "notificationId" to (id * 10 + if(event == "day_before") 1 else 2).toInt()))
            .build()
        workManager.enqueueUniqueWork("hatch_alarm_${id}_${event}", ExistingWorkPolicy.REPLACE, request)
    }
    private fun cancelReminders(id: Long) {
        workManager.cancelUniqueWork("hatch_alarm_${id}_day_before")
        workManager.cancelUniqueWork("hatch_alarm_${id}_hatch_day")
    }
    override fun onCleared() { db.close(); super.onCleared() }
}
