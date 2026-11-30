package com.winsmediatama.kenari.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object BackupManager {
    private const val FORMAT = "kenari-backup"
    private const val VERSION = 1

    fun export(context: Context, uri: Uri, birds: List<BirdEntity>, alarms: List<BreedingAlarmEntity>) {
        val root = JSONObject().put("format", FORMAT).put("version", VERSION).put("createdAt", System.currentTimeMillis())
        val birdArray = JSONArray()
        val photoMap = JSONObject()
        birds.forEach { b ->
            birdArray.put(JSONObject()
                .put("id", b.id).put("ringId", b.ringId).put("name", b.name).put("sex", b.sex)
                .put("hatchDate", b.hatchDate ?: JSONObject.NULL).put("breed", b.breed).put("colorMutation", b.colorMutation)
                .put("origin", b.origin).put("fatherId", b.fatherId ?: JSONObject.NULL).put("motherId", b.motherId ?: JSONObject.NULL)
                .put("photoUri", b.photoUri ?: JSONObject.NULL).put("notes", b.notes).put("category", b.category)
                .put("cage", b.cage).put("createdAt", b.createdAt))
            val photo = b.photoUri
            if (!photo.isNullOrBlank()) runCatching {
                val photoUri = Uri.parse(photo)
                val bytes = if (photoUri.scheme == "file") java.io.File(photoUri.path ?: "").takeIf { it.exists() }?.readBytes() else context.contentResolver.openInputStream(photoUri)?.use { it.readBytes() }
                if (bytes != null && bytes.isNotEmpty()) photoMap.put(b.id.toString(), Base64.getEncoder().encodeToString(bytes))
            }
        }
        val alarmArray = JSONArray()
        alarms.forEach { a -> alarmArray.put(JSONObject().put("id", a.id).put("eggDate", a.eggDate).put("fatherId", a.fatherId).put("motherId", a.motherId).put("note", a.note).put("createdAt", a.createdAt)) }
        root.put("birds", birdArray).put("alarms", alarmArray).put("photos", photoMap)
        context.contentResolver.openOutputStream(uri, "w")?.use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("backup.json"))
                zip.write(root.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        } ?: error("Tidak dapat membuka file tujuan backup.")
    }

    data class Restored(val birds: List<BirdEntity>, val alarms: List<BreedingAlarmEntity>, val photoCount: Int)

    fun import(context: Context, uri: Uri): Restored {
        val input = context.contentResolver.openInputStream(uri) ?: error("File backup tidak dapat dibuka.")
        val jsonBytes = ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            var found: ByteArray? = null
            while (entry != null) {
                if (entry.name == "backup.json") {
                    val out = ByteArrayOutputStream()
                    zip.copyTo(out)
                    found = out.toByteArray()
                    break
                }
                entry = zip.nextEntry
            }
            found ?: error("File backup tidak valid: backup.json tidak ditemukan.")
        }
        val root = JSONObject(String(jsonBytes, Charsets.UTF_8))
        require(root.optString("format") == FORMAT) { "Format backup bukan Kenari Tasikmalaya." }
        require(root.optInt("version") <= VERSION) { "Backup dibuat dengan versi lebih baru. Update aplikasi terlebih dahulu." }
        val photos = root.optJSONObject("photos") ?: JSONObject()
        val birdsJson = root.getJSONArray("birds")
        val restoredBirds = (0 until birdsJson.length()).map { i ->
            val j = birdsJson.getJSONObject(i)
            val id = j.getLong("id")
            var photoUri = j.optString("photoUri").takeUnless { it == "null" || it.isBlank() }
            val encoded = photos.optString(id.toString())
            if (encoded.isNotBlank()) {
                val bytes = Base64.getDecoder().decode(encoded)
                val file = java.io.File(context.filesDir, "kenari_backup_photos/${id}_${System.currentTimeMillis()}.img")
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
                photoUri = Uri.fromFile(file).toString()
            }
            BirdEntity(id = id, ringId = j.getString("ringId"), name = j.optString("name"), sex = j.optString("sex"),
                hatchDate = if(j.isNull("hatchDate")) null else j.optLong("hatchDate"), breed = j.optString("breed"),
                colorMutation = j.optString("colorMutation"), origin = j.optString("origin"),
                fatherId = if(j.isNull("fatherId")) null else j.optLong("fatherId"), motherId = if(j.isNull("motherId")) null else j.optLong("motherId"),
                photoUri = photoUri, notes = j.optString("notes"), category = j.optString("category", "INDUKAN"),
                cage = j.optString("cage"), createdAt = j.optLong("createdAt", System.currentTimeMillis()))
        }
        val alarmJson = root.getJSONArray("alarms")
        val restoredAlarms = (0 until alarmJson.length()).map { i ->
            val j = alarmJson.getJSONObject(i)
            BreedingAlarmEntity(id = j.getLong("id"), eggDate = j.getLong("eggDate"), fatherId = j.getLong("fatherId"),
                motherId = j.getLong("motherId"), note = j.optString("note"), createdAt = j.optLong("createdAt", System.currentTimeMillis()))
        }
        return Restored(restoredBirds, restoredAlarms, photos.length())
    }
}
