package com.aaronchancey.poker.persistence

import com.aaronchancey.poker.kpoker.history.HandHistory
import java.io.File
import kotlinx.serialization.json.Json

interface PersistenceManager {
    fun saveRoom(roomData: RoomStateData)
    fun loadRooms(): List<RoomStateData>
    fun loadRoom(roomId: String): RoomStateData?
    fun deleteRoom(roomId: String)
    fun getRoomFile(roomId: String): File?
    fun getAllRoomFiles(): List<File>
}

interface HandHistoryStore {
    fun appendHistory(roomId: String, history: HandHistory)
}

class FilePersistenceManager(
    private val rootDir: File = File("data/rooms"),
) : PersistenceManager,
    HandHistoryStore {

    private val json = Json {
        ignoreUnknownKeys = true
    }

    init {
        if (!rootDir.exists()) {
            rootDir.mkdirs()
        }
    }

    override fun saveRoom(roomData: RoomStateData) {
        val file = getFile(roomData.roomId)
        val content = json.encodeToString(RoomStateData.serializer(), roomData)
        file.writeText(content)
    }

    override fun loadRooms(): List<RoomStateData> {
        if (!rootDir.exists()) return emptyList()

        return getAllRoomFiles()
            .mapNotNull { file ->
                try {
                    val content = file.readText()
                    json.decodeFromString(RoomStateData.serializer(), content)
                } catch (e: Exception) {
                    println("Failed to load room from ${file.name}: ${e.message}")
                    null
                }
            }
    }

    override fun loadRoom(roomId: String): RoomStateData? = getRoomFile(roomId)?.let { file ->
        return try {
            val content = file.readText()
            json.decodeFromString(RoomStateData.serializer(), content)
        } catch (e: Exception) {
            println("Failed to load room $roomId: ${e.message}")
            null
        }
    }

    override fun deleteRoom(roomId: String) {
        getRoomFile(roomId)?.delete()
        getHistoryFile(roomId).let { file ->
            if (file.exists()) {
                file.delete()
            }
        }
    }

    override fun getRoomFile(roomId: String): File? = getFile(roomId).takeIf { it.exists() }

    override fun getAllRoomFiles(): List<File> {
        if (!rootDir.exists()) return emptyList()
        return rootDir.listFiles { _, name -> name.endsWith(".json") }?.toList() ?: emptyList()
    }

    override fun appendHistory(roomId: String, history: HandHistory) {
        val file = getHistoryFile(roomId)
        file.appendText("${json.encodeToString(HandHistory.serializer(), history)}\n")
    }

    private fun getFile(roomId: String) = File(rootDir, "$roomId.json")

    private fun getHistoryFile(roomId: String) = File(rootDir, "$roomId-history.jsonl")
}
