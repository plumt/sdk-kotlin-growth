package net.plumt.growth.update.internal

import net.plumt.growth.update.PlayUpdateAvailability
import net.plumt.growth.update.PlayUpdateStrategy
import net.plumt.growth.update.PlayUpdateStrategyConfig
import net.plumt.growth.update.PlayUpdateType

internal class DefaultPlayUpdateStrategy(
    private val config: PlayUpdateStrategyConfig = PlayUpdateStrategyConfig.DEFAULT,
) : PlayUpdateStrategy {

    override fun choose(available: PlayUpdateAvailability.Available): PlayUpdateType? {
        val staleness = available.stalenessDays
        val immediateByStaleness = config.immediateMinStalenessDays != null &&
            staleness != null && staleness >= config.immediateMinStalenessDays!!
        if (available.immediateAllowed && (available.priority >= config.immediateMinPriority || immediateByStaleness)) {
            return PlayUpdateType.Immediate
        }
        val flexibleByStaleness = (staleness ?: 0) >= config.flexibleMinStalenessDays &&
            (staleness != null || config.flexibleMinStalenessDays == 0)
        if (available.flexibleAllowed && available.priority >= config.flexibleMinPriority && flexibleByStaleness) {
            return PlayUpdateType.Flexible
        }
        return null
    }
}
