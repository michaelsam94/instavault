package app.instavault.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.kotlin.psi.KtTypeReference
import java.net.URI

/**
 * Money is stored as [app.instavault.model.Piasters] (Long). A Double or Float
 * whose name refers to money is a build-breaking error.
 */
class NoFloatingPointMoney(config: Config) : Rule(
    config,
    "Money must use Piasters (Long). Double and Float must not hold monetary amounts.",
    URI("https://instavault.app/rules/NoFloatingPointMoney"),
) {
    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)
        val name = property.name ?: return
        val type = property.typeReference
        if (isMoneyName(name) && isFloatingPoint(type)) {
            reportMoney(property)
        }
    }

    override fun visitParameter(parameter: KtParameter) {
        super.visitParameter(parameter)
        val name = parameter.name ?: return
        if (isMoneyName(name) && isFloatingPoint(parameter.typeReference)) {
            reportMoney(parameter)
        }
    }

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        val name = function.name ?: return
        if (isMoneyName(name) && isFloatingPoint(function.typeReference)) {
            reportMoney(function)
        }
    }

    override fun visitTypeAlias(typeAlias: KtTypeAlias) {
        super.visitTypeAlias(typeAlias)
        val name = typeAlias.name ?: return
        if (isMoneyName(name) && isFloatingPoint(typeAlias.getTypeReference())) {
            reportMoney(typeAlias)
        }
    }

    private fun reportMoney(element: org.jetbrains.kotlin.psi.KtNamedDeclaration) {
        report(
            Finding(
                entity = Entity.atName(element),
                message = "Money must not be Double or Float. Use Piasters.",
            ),
        )
    }

    private fun isFloatingPoint(type: KtTypeReference?): Boolean {
        val text = type?.text?.replace("\\s".toRegex(), "") ?: return false
        return text == "Double" ||
            text == "Float" ||
            text == "kotlin.Double" ||
            text == "kotlin.Float" ||
            text.endsWith(".Double") ||
            text.endsWith(".Float")
    }

    private fun isMoneyName(name: String): Boolean =
        MONEY.containsMatchIn(name)

    private companion object {
        val MONEY = Regex(
            "(amount|balance|fee|money|price|piaster|ledger|hold)",
            RegexOption.IGNORE_CASE,
        )
    }
}
