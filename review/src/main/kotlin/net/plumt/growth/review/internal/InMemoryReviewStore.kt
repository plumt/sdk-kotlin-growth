package net.plumt.growth.review.internal

import net.plumt.growth.review.ReviewState
import net.plumt.growth.review.ReviewStore

internal class InMemoryReviewStore(initial: ReviewState = ReviewState()) : ReviewStore {
    @Volatile
    private var state: ReviewState = initial

    override suspend fun load(): ReviewState = state

    override suspend fun save(state: ReviewState) {
        this.state = state
    }
}
