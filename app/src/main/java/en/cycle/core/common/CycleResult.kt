package en.cycle.core.common

sealed interface CycleResult<out T> {
    data class Success<out T>(val data: T) : CycleResult<T>
    data class Error(val exception: Throwable, val message: String? = null) : CycleResult<Nothing>
    data object Loading : CycleResult<Nothing>
}

inline fun <T, R> CycleResult<T>.map(transform: (T) -> R): CycleResult<R> {
    return when (this) {
        is CycleResult.Success -> CycleResult.Success(transform(data))
        is CycleResult.Error -> this
        is CycleResult.Loading -> CycleResult.Loading
    }
}

fun <T> CycleResult<T>.getOrNull(): T? {
    return (this as? CycleResult.Success)?.data
}

fun <T> CycleResult<T>.getOrDefault(defaultValue: T): T {
    return (this as? CycleResult.Success)?.data ?: defaultValue
}
