package com.personal.assistant.features

/**
 * A readable Unicode form of a LaTeX formula. Not typesetting: fractions are written with a slash and what has
 * no Unicode form keeps its name.
 */
object MathText {
    private val SYMBOLS = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε",
        "zeta" to "ζ", "eta" to "η", "theta" to "θ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ", "phi" to "φ", "varphi" to "φ", "chi" to "χ",
        "psi" to "ψ", "omega" to "ω", "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        "times" to "×", "div" to "÷", "cdot" to "·", "pm" to "±", "mp" to "∓", "le" to "≤", "leq" to "≤",
        "ge" to "≥", "geq" to "≥", "ne" to "≠", "neq" to "≠", "approx" to "≈", "equiv" to "≡", "sim" to "∼",
        "propto" to "∝", "infty" to "∞", "sum" to "∑", "prod" to "∏", "int" to "∫", "partial" to "∂",
        "nabla" to "∇", "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "Rightarrow" to "⇒",
        "Leftrightarrow" to "⇔", "in" to "∈", "notin" to "∉", "subset" to "⊂", "cup" to "∪", "cap" to "∩",
        "forall" to "∀", "exists" to "∃", "degree" to "°", "circ" to "°", "ldots" to "…", "cdots" to "⋯",
        "quad" to "  ", "qquad" to "    ",
    )
    private val SUP = "0123456789+-=()ni".zip("⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ").toMap()
    private val SUB = "0123456789+-=()aeox".zip("₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑₒₓ").toMap()

    private val FRAC = Regex("\\\\[dt]?frac\\s*\\{((?:[^{}]|\\{[^{}]*})*)}\\s*\\{((?:[^{}]|\\{[^{}]*})*)}")
    private val ROOT = Regex("\\\\sqrt\\s*\\{((?:[^{}]|\\{[^{}]*})*)}")
    private val WORDS = Regex("\\\\(?:text|mathrm|mathbf|mathit|operatorname)\\s*\\{([^{}]*)}")
    private val SCRIPT = Regex("([\\^_])(?:\\{([^{}]*)}|(\\\\[A-Za-z]+|[^\\s{}\\\\]))")
    private val COMMAND = Regex("\\\\([A-Za-z]+)")

    private fun grouped(s: String) = if (s.length > 1 && s.any { it in "+-−*/ =" }) "($s)" else s

    fun render(latex: String): String {
        var s = latex.replace("\\left", "").replace("\\right", "").replace("\\\\", "\n")
            .replace("\\,", " ").replace("\\;", " ").replace("\\!", "").replace("&", "")
        s = WORDS.replace(s) { it.groupValues[1] }
        // Innermost first, a few levels deep.
        repeat(3) {
            s = FRAC.replace(s) { grouped(it.groupValues[1].trim()) + "/" + grouped(it.groupValues[2].trim()) }
            s = ROOT.replace(s) { "√" + grouped(it.groupValues[1].trim()) }
        }
        // Names before scripts, so "^\circ" and "_\pi" work.
        s = COMMAND.replace(s) { SYMBOLS[it.groupValues[1]] ?: it.groupValues[1] }
        s = SCRIPT.replace(s) { m ->
            val up = m.groupValues[1] == "^"
            val body = m.groupValues[2].ifEmpty { m.groupValues[3] }
            val table = if (up) SUP else SUB
            when {
                body == "°" -> "°"
                body.isNotEmpty() && body.all { it in table } -> body.map { table.getValue(it) }.joinToString("")
                else -> m.groupValues[1] + grouped(body)
            }
        }
        return s.replace("{", "").replace("}", "").replace(Regex("[ \t]+"), " ").trim()
    }
}
