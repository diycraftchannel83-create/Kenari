package com.winsmediatama.kenari.data
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class BirdRepository(private val dao: BirdDao) {
    val birds: Flow<List<BirdEntity>> = dao.observeAll()

    suspend fun save(bird: BirdEntity): Result<Long> {
        val ring = bird.ringId.trim()
        if (ring.isBlank()) return Result.failure(IllegalArgumentException("Nomor ring wajib diisi"))
        if (dao.countRingDuplicate(ring, bird.id) > 0) {
            return Result.failure(IllegalArgumentException("Nomor ring sudah terdaftar"))
        }
        val normalized = bird.copy(ringId = ring)
        return if (bird.id == 0L) Result.success(dao.insert(normalized))
        else {
            dao.update(normalized)
            Result.success(bird.id)
        }
    }

    suspend fun seedDemoIfEmpty() {
        val existing = dao.observeAll().first()
        if (existing.isNotEmpty()) {
            // Refresh only built-in demo records; never replace photos of user-created birds.
            existing.firstOrNull { it.ringId == "KTS-001" && it.origin.startsWith("Demo") }?.let {
                dao.update(it.copy(photoUri = "android.resource://com.winsmediatama.kenari/drawable/indukan_jantan1"))
            }
            existing.firstOrNull { it.ringId == "KTS-002" && it.origin.startsWith("Demo") }?.let {
                dao.update(it.copy(photoUri = "android.resource://com.winsmediatama.kenari/drawable/indukan_betina1"))
            }
            existing.firstOrNull { it.ringId == "KTS-003" && (it.origin == "Anakan demo" || it.origin.startsWith("Demo")) }?.let {
                dao.update(it.copy(photoUri = "android.resource://com.winsmediatama.kenari/drawable/anakan1"))
            }
            return
        }
        val now = System.currentTimeMillis()
        val fatherId = dao.insert(BirdEntity(ringId = "KTS-001", name = "Golden Voice", sex = "Jantan", hatchDate = now - 720L*86400000, breed = "Yorkshire / lokal", colorMutation = "Yellow Intensive", origin = "Demo • Kenari Tasikmalaya", fatherId = null, motherId = null, photoUri = "android.resource://com.winsmediatama.kenari/drawable/indukan_jantan1", notes = "Data contoh jantan indukan. Silakan edit atau hapus.", category = "INDUKAN", createdAt = now))
        val motherId = dao.insert(BirdEntity(ringId = "KTS-002", name = "Luna Red-Orange", sex = "Betina", hatchDate = now - 680L*86400000, breed = "Yorkshire / lokal", colorMutation = "Red Orange", origin = "Demo • Kenari Tasikmalaya", fatherId = null, motherId = null, photoUri = "android.resource://com.winsmediatama.kenari/drawable/indukan_betina1", notes = "Data contoh betina indukan. Silakan edit atau hapus.", category = "INDUKAN", createdAt = now))
        dao.insert(BirdEntity(ringId = "KTS-003", name = "Ruby Junior", sex = "Jantan", hatchDate = now - 95L*86400000, breed = "Yorkshire / lokal", colorMutation = "Red White", origin = "Anakan demo", fatherId = fatherId, motherId = motherId, photoUri = "android.resource://com.winsmediatama.kenari/drawable/anakan1", notes = "Anakan contoh jantan merah-putih untuk demonstrasi geneologi. Edit data dan foto sesuai kebutuhan.", category = "ANAKAN", createdAt = now))
    }

    suspend fun delete(bird: BirdEntity) = dao.delete(bird)
}
