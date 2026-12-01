package com.twinai.app.core.memory

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Fail-closed bounded JSON persistence shared by local memory/profile stores. */
internal object BoundedJsonFile {
    fun readArray(file: File, maxBytes: Long): JSONArray {
        check(file.isFile) { "Файл хранилища отсутствует" }
        check(file.length() <= maxBytes) { "Файл хранилища превышает допустимый размер" }
        val array = try {
            JSONArray(file.readText(Charsets.UTF_8))
        } catch (error: Exception) {
            throw IllegalStateException("Файл хранилища повреждён; исходные данные сохранены", error)
        }
        for (i in 0 until array.length()) {
            check(array.optJSONObject(i) != null) {
                "Хранилище содержит запись неверного формата; исходные данные сохранены"
            }
        }
        return array
    }

    fun readObject(file: File, maxBytes: Long): JSONObject {
        check(file.isFile) { "Файл профиля отсутствует" }
        check(file.length() <= maxBytes) { "Файл профиля превышает допустимый размер" }
        return try {
            JSONObject(file.readText(Charsets.UTF_8))
        } catch (error: Exception) {
            throw IllegalStateException("Файл профиля повреждён; исходные данные сохранены", error)
        }
    }

    fun write(file: File, content: String, maxBytes: Long) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        require(bytes.size <= maxBytes) { "Файл хранилища превышает допустимый размер" }
        val parent = checkNotNull(file.parentFile)
        check(parent.isDirectory || parent.mkdirs()) { "Не удалось создать каталог хранилища" }
        val tmp = File(parent, ".${file.name}.${UUID.randomUUID()}.tmp")
        try {
            tmp.outputStream().buffered().use { output ->
                output.write(bytes)
                output.flush()
            }
            try {
                Files.move(
                    tmp.toPath(), file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}
