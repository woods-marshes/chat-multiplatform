package com.github.woodsmarshes.chat.core.database.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import app.cash.sqldelight.Query
import app.cash.sqldelight.SuspendingTransacter
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.TransacterBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.coroutines.CoroutineContext

/**
 * Project-owned keyed [PagingSource] for SQLDelight keyset queries.
 *
 * Pager creates a fresh [PagingSource] instance before calling [getRefreshKey]
 * on invalidation or refresh. This implementation derives the refresh key
 * directly from [PagingState.anchorPosition] and [keyOfRow], then aligns the
 * anchor key to full page boundaries in [load]. It never relies on per-instance
 * boundary cache state being populated before the first load.
 *
 * The source also observes the boundary query when the dataset is empty so
 * inserting the first row invalidates it. SQLDelight's generated mutators
 * notify listeners unconditionally, so the observed query must be registered
 * even for an empty result.
 *
 * @param queryProvider keyset query for `[beginInclusive, endExclusive)` in
 * query order; a null `endExclusive` is the open-ended tail.
 * @param pageBoundariesProvider returns page boundary keys ordered in query
 * order. When the anchor exists in the dataset it must be included in the
 * result; a null or missing anchor returns aligned boundaries only.
 * @param keyOfRow extracts the keyset key from a loaded row for anchor refresh.
 *
 * PagerConfig.initialLoadSize should match pageSize because the boundary
 * spacing is derived from the load size of each generation's first load.
 */
internal class KeyedQueryPagingSource<Key : Any, RowType : Any>(
    private val queryProvider: (beginInclusive: Key, endExclusive: Key?) -> Query<RowType>,
    private val pageBoundariesProvider: (anchor: Key?, limit: Long) -> Query<Key>,
    private val transacter: TransacterBase,
    private val context: CoroutineContext,
    private val keyOfRow: (RowType) -> Key,
) : PagingSource<Key, RowType>(),
    Query.Listener {
    @Volatile
    private var observedQuery: Query<*>? = null

    private var baseBoundaries: List<Key>? = null

    override val jumpingSupported: Boolean
        get() = false

    init {
        registerInvalidatedCallback {
            val query = observedQuery
            observedQuery = null
            query?.removeListener(this)
        }
    }

    override fun queryResultsChanged() {
        invalidate()
    }

    override fun getRefreshKey(state: PagingState<Key, RowType>): Key? {
        val anchorPosition = state.anchorPosition ?: return null
        val anchorRow = state.closestItemToPosition(anchorPosition) ?: return null
        return keyOfRow(anchorRow)
    }

    override suspend fun load(params: LoadParams<Key>): LoadResult<Key, RowType> =
        withContext(context) {
            if (invalid) return@withContext LoadResult.Invalid()
            try {
                val result =
                    when (transacter) {
                        is Transacter -> {
                            transacter.transactionWithResult(bodyWithReturn = { loadPage(params) })
                        }

                        is SuspendingTransacter -> {
                            transacter.transactionWithResult(bodyWithReturn = { loadPage(params) })
                        }
                    }
                if (invalid) LoadResult.Invalid() else result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (error is IllegalArgumentException) throw error
                LoadResult.Error(error)
            }
        }

    private fun loadPage(params: LoadParams<Key>): LoadResult<Key, RowType> =
        when (params) {
            is LoadParams.Refresh -> loadRefresh(params)
            is LoadParams.Append -> loadAdjacentPage(params.key, params.loadSize.toLong())
            is LoadParams.Prepend -> loadAdjacentPage(params.key, params.loadSize.toLong())
        }

    private fun loadRefresh(params: LoadParams.Refresh<Key>): LoadResult<Key, RowType> {
        val limit = params.loadSize.toLong()
        val refreshKey = params.key
        if (refreshKey == null) {
            val aligned = loadAlignedBoundaries(limit)
            if (aligned.isEmpty()) {
                return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
            }
            return loadBoundaryPage(aligned, index = 0)
        }

        // A single anchor-aware boundary query supplies both the aligned
        // boundaries and the anchor insertion point, avoiding a second window
        // scan over the whole conversation on every invalidation refresh.
        val anchorQuery = pageBoundariesProvider(refreshKey, limit)
        observe(anchorQuery)
        val boundaries = anchorQuery.executeAsList()
        if (boundaries.isEmpty()) {
            baseBoundaries = emptyList()
            return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
        }

        val anchorIndex = boundaries.indexOf(refreshKey)
        if (anchorIndex < 0) {
            // The anchor row disappeared between generations; the provider
            // returns aligned boundaries when the reference is not present.
            baseBoundaries = boundaries
            return loadBoundaryPage(boundaries, index = 0)
        }
        if (anchorIndex == 0) {
            baseBoundaries = boundaries
            val endExclusive = boundaries.getOrNull(1)
            return loadPageQuery(
                beginInclusive = refreshKey,
                endExclusive = endExclusive,
                prevKey = null,
                nextKey = endExclusive,
            )
        }

        val pageKey = boundaries[anchorIndex - 1]
        val endExclusive = boundaries.getOrNull(anchorIndex + 1)
        val prevKey = boundaries.getOrNull(anchorIndex - 2)
        // The refreshed page may start at an aligned boundary or merge two
        // aligned pages when the anchor itself was on a boundary. Compute the
        // aligned grid lazily only if an adjacent page is actually requested.
        baseBoundaries = null
        return loadPageQuery(
            beginInclusive = pageKey,
            endExclusive = endExclusive,
            prevKey = prevKey,
            nextKey = endExclusive,
        )
    }

    private fun loadAdjacentPage(
        key: Key,
        limit: Long,
    ): LoadResult<Key, RowType> {
        val boundaries = baseBoundaries ?: loadAlignedBoundaries(limit)
        if (boundaries.isEmpty()) {
            return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
        }

        val index = boundaries.indexOf(key)
        if (index >= 0) {
            return loadBoundaryPage(boundaries, index)
        }

        // The cached boundaries no longer contain this page key. Let Pager
        // invalidate this source and rebuild a generation from its anchor.
        return LoadResult.Invalid()
    }

    private fun loadAlignedBoundaries(limit: Long): List<Key> {
        val query = pageBoundariesProvider(null, limit)
        observe(query)
        return query.executeAsList().also { baseBoundaries = it }
    }

    private fun loadBoundaryPage(
        boundaries: List<Key>,
        index: Int,
    ): LoadResult<Key, RowType> {
        val beginInclusive = boundaries[index]
        val endExclusive = boundaries.getOrNull(index + 1)
        return loadPageQuery(
            beginInclusive = beginInclusive,
            endExclusive = endExclusive,
            prevKey = boundaries.getOrNull(index - 1),
            nextKey = endExclusive,
        )
    }

    private fun loadPageQuery(
        beginInclusive: Key,
        endExclusive: Key?,
        prevKey: Key?,
        nextKey: Key?,
    ): LoadResult<Key, RowType> {
        val query = queryProvider(beginInclusive, endExclusive)
        observe(query)
        val data = query.executeAsList()
        return LoadResult.Page(
            data = data,
            prevKey = prevKey,
            nextKey = nextKey,
        )
    }

    private fun observe(query: Query<*>) {
        val previous = observedQuery
        if (previous === query) return
        previous?.removeListener(this)
        observedQuery = query
        query.addListener(this)
        if (invalid) {
            query.removeListener(this)
            if (observedQuery === query) {
                observedQuery = null
            }
        }
    }
}
