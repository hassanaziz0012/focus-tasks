package app.focustasks.core

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Tolerant JSON for everything we persist: unknown keys are ignored and defaults are written. */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
}

/** One small typed value that is kept on disk (settings, the running timer, updater state...). */
interface JsonStore<T> {
    val data: Flow<T>
    suspend fun get(): T = data.first()

    /** Atomic read-modify-write. Returns once the new value is on disk. */
    suspend fun update(transform: (T) -> T): T
}

/** Creates stores. Each name must be opened once per process, so keep the result in a singleton. */
interface JsonStoreFactory {
    fun <T> create(name: String, serializer: KSerializer<T>, default: T): JsonStore<T>
}

class FileJsonStoreFactory(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) : JsonStoreFactory {
    override fun <T> create(name: String, serializer: KSerializer<T>, default: T): JsonStore<T> {
        val store = DataStoreFactory.create(
            serializer = JsonSerializer(serializer, default),
            corruptionHandler = ReplaceFileCorruptionHandler { default },
            scope = CoroutineScope(dispatchers.io + SupervisorJob()),
            produceFile = { context.dataStoreFile("$name.json") },
        )
        return FileJsonStore(store)
    }
}

private class FileJsonStore<T>(private val store: DataStore<T>) : JsonStore<T> {
    override val data: Flow<T> = store.data
    override suspend fun update(transform: (T) -> T): T = store.updateData { transform(it) }
}

private class JsonSerializer<T>(
    private val serializer: KSerializer<T>,
    override val defaultValue: T,
) : Serializer<T> {
    override suspend fun readFrom(input: InputStream): T = try {
        AppJson.decodeFromString(serializer, input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Unreadable store", e)
    }

    override suspend fun writeTo(t: T, output: OutputStream) {
        output.write(AppJson.encodeToString(serializer, t).encodeToByteArray())
    }
}

/** For tests and previews. */
class InMemoryJsonStore<T>(initial: T) : JsonStore<T> {
    private val state = MutableStateFlow(initial)
    override val data: Flow<T> = state
    override suspend fun update(transform: (T) -> T): T = state.updateAndGet(transform)
}

class InMemoryJsonStoreFactory : JsonStoreFactory {
    private val stores = mutableMapOf<String, JsonStore<*>>()

    /** The same name returns the same store, so a test can rebuild an object and see its old state. */
    @Suppress("UNCHECKED_CAST")
    override fun <T> create(name: String, serializer: KSerializer<T>, default: T): JsonStore<T> =
        synchronized(stores) { stores.getOrPut(name) { InMemoryJsonStore(default) } as JsonStore<T> }
}
