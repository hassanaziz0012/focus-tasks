package app.focustasks.core

import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** The user's day, following midnight, the day start setting and clock changes while someone is looking. */
fun AppContainer.todayFlow(): Flow<LocalDate> = flow {
    while (true) {
        emit(time.today())
        delay(20_000)
    }
}.distinctUntilChanged().flowOn(dispatchers.default)
