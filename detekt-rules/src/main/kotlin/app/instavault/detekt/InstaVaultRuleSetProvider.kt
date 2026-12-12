package app.instavault.detekt

import dev.detekt.api.Config
import dev.detekt.api.Rule
import dev.detekt.api.RuleName
import dev.detekt.api.RuleSet
import dev.detekt.api.RuleSetId
import dev.detekt.api.RuleSetProvider

class InstaVaultRuleSetProvider : RuleSetProvider {
    override val ruleSetId = RuleSetId("instavault")

    override fun instance(): RuleSet = RuleSet(
        ruleSetId,
        mapOf<RuleName, (Config) -> Rule>(
            RuleName("NoFloatingPointMoney") to { config -> NoFloatingPointMoney(config) },
        ),
    )
}
