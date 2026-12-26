package com.github.woodsmarshes.chat.core.yjs

/** Base type for failures reported by this library. */
public open class YjsException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

/** Malformed or unsupported bytes were rejected while decoding an external payload. */
public class YjsDecodingException(
    public val format: String,
    cause: Throwable,
) : YjsException(
        message = "failed to decode $format: ${cause.message ?: cause::class}",
        cause = cause,
    )

/** A configured update resource limit was exceeded before document mutation began. */
public class YjsUpdateLimitException(
    public val limit: String,
    public val maximum: Long,
    public val actual: Long,
) : YjsException("update $limit exceeds limit $maximum: $actual")

/** Immutable, per-document limits applied before integrating an update. */
public data class YUpdateLimits(
    val maxEncodedBytes: Int = Int.MAX_VALUE,
    val maxStructs: Int = Int.MAX_VALUE,
    val maxDeleteRanges: Int = Int.MAX_VALUE,
) {
    init {
        require(maxEncodedBytes > 0) { "maxEncodedBytes must be positive" }
        require(maxStructs > 0) { "maxStructs must be positive" }
        require(maxDeleteRanges > 0) { "maxDeleteRanges must be positive" }
    }

    internal fun requireEncodedSize(size: Int) {
        if (size > maxEncodedBytes) {
            throw YjsUpdateLimitException("encoded byte size", maxEncodedBytes.toLong(), size.toLong())
        }
    }

    internal fun requireStructCount(count: Int) {
        if (count > maxStructs) {
            throw YjsUpdateLimitException("struct count", maxStructs.toLong(), count.toLong())
        }
    }

    internal fun requireDeleteRangeCount(count: Int) {
        if (count > maxDeleteRanges) {
            throw YjsUpdateLimitException("delete range count", maxDeleteRanges.toLong(), count.toLong())
        }
    }

    public companion object {
        public val DEFAULT: YUpdateLimits = YUpdateLimits()
    }
}

/**
 * Runtime policies kept separate from Yjs-compatible document options.
 *
 * Thread-access enforcement is not available in common Kotlin: callers must serialize every
 * access to a [YDoc] to the same context.
 */
public data class YDocRuntimeOptions(
    val updateLimits: YUpdateLimits = YUpdateLimits.DEFAULT,
    val standardUpdatePolicy: YStandardUpdatePolicy = YStandardUpdatePolicy.ALLOW_LOSSLESS_EXTENSIONS,
) {
    public companion object {
        public val DEFAULT: YDocRuntimeOptions = YDocRuntimeOptions()
    }
}

/** Controls whether local transactions may contain Kotlin-only lossless extensions. */
public enum class YStandardUpdatePolicy {
    /** Allow extensions unless a standard update listener makes a standard wire update mandatory. */
    ALLOW_LOSSLESS_EXTENSIONS,

    /** Atomically reject every local transaction that cannot be represented as a standard Yjs update. */
    REQUIRE_STANDARD,
}

internal class DecodedCountBudget(
    private val limit: String,
    private val maximum: Int,
) {
    private var count: Int = 0

    fun consume(amount: Int) {
        check(amount >= 0) { "decoded count must be non-negative" }
        if (amount > maximum - count) {
            throw YjsUpdateLimitException(limit, maximum.toLong(), count.toLong() + amount)
        }
        count += amount
    }
}

internal class DecodedUpdateBudget(
    maxStructs: Int,
    maxDeleteRanges: Int,
) {
    val structs: DecodedCountBudget = DecodedCountBudget("struct count", maxStructs)
    val deleteRanges: DecodedCountBudget = DecodedCountBudget("delete range count", maxDeleteRanges)
}

internal inline fun <T> decodeBoundary(
    format: String,
    block: () -> T,
): T =
    try {
        block()
    } catch (error: YjsException) {
        throw error
    } catch (error: RuntimeException) {
        throw YjsDecodingException(format, error)
    }
