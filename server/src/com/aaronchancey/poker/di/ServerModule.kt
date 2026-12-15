package com.aaronchancey.poker.di

import com.aaronchancey.poker.persistence.FilePersistenceManager
import com.aaronchancey.poker.persistence.HandHistoryStore
import com.aaronchancey.poker.persistence.PersistenceManager
import com.aaronchancey.poker.room.Lobby
import com.aaronchancey.poker.room.RoomFileSync
import com.aaronchancey.poker.room.RoomFileWatcher
import com.aaronchancey.poker.ws.ConnectionManager
import kotlin.time.Clock
import org.koin.dsl.binds
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

val serverModule = module {
    single<Clock> { Clock.System }
    single<FilePersistenceManager>() binds arrayOf(PersistenceManager::class, HandHistoryStore::class)
    single<RoomFileWatcher>()
    single<ConnectionManager>()
    single<Lobby>()
    single<RoomFileSync>()
}
