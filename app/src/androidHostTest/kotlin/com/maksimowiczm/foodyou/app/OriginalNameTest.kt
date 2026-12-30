package com.maksimowiczm.foodyou.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class OriginalNameTest {

    private val roots = checkNotNull(System.getProperty("checkedTexts")).split(",")

    // Package names of the original stay (ADR-0003), and so does the address of this repository.
    private val original =
        Regex(
            """\bFood.You\b|(?<!psm8/|Theme\.)\bFoodYou\b|(?i:food-you|maksimowicz(?!m\.foodyou))|[/=]com\.maksimowiczm"""
        )

    // Not across an empty line: a heading can end in "Food" and the next text start with "You".
    private val wrappedName = Regex("""\bFood[ \t\r]*\n[ \t]*You\b""")

    private val credit =
        setOf(
            // README
            "Based on [Food You](https://github.com/maksimowiczm/FoodYou) by Mateusz Maksimowicz.",
            "or endorsed by the author of Food You.",
            "The APK is written to `androidApp/build/outputs/apk/debug/`. Kcalibi installs next to Food You and",
            "problems with Kcalibi to the author of Food You.",
            "Copyright (C) 2024-2026 Mateusz Maksimowicz",
            // Store texts
            "Based on Food You by Mateusz Maksimowicz.",
            "Kcalibi is a personal project, mostly written with AI. It comes without warranty and is not connected to or endorsed by the author of Food You.",
            "Aplikacja powstała na podstawie Food You, którego autorem jest Mateusz Maksimowicz.",
            "Kcalibi to prywatny projekt, w większości napisany z użyciem AI. Jest udostępniany bez gwarancji, nie jest powiązany z autorem Food You ani przez niego popierany.",
            // About
            """<string name="description_based_on_food_you">Based on Food You by Mateusz Maksimowicz</string>""",
            """<string name="description_personal_project">Kcalibi is a personal project, mostly written with AI. It comes without warranty and is not connected to or endorsed by the author of Food You.</string>""",
            """<string name="description_based_on_food_you">Oparte na Food You autorstwa Mateusza Maksimowicza</string>""",
            """<string name="description_personal_project">Kcalibi to prywatny projekt, w większości napisany z użyciem AI. Jest udostępniany bez gwarancji, nie jest powiązany z autorem Food You ani przez niego popierany.</string>""",
            """val originalAppUri = "https://github.com/maksimowiczm/FoodYou"""",
            // Translators, on the language screen
            """private val me = Author("Mateusz Maksimowicz", "https://github.com/maksimowiczm")""",
        )

    private val donation =
        setOf(
            "## Support the author of Food You",
            "Kcalibi takes no donations. These addresses belong to Mateusz Maksimowicz, the author of Food You:",
            "- [Ko-fi](https://ko-fi.com/maksimowiczm)",
            """<string name="description_sponsor">Support the author of Food You</string>""",
            """<string name="description_sponsor">Wesprzyj autora Food You</string>""",
            """onClick = { uriHandler.openUri("https://ko-fi.com/maksimowiczm/5") },""",
            """Text("ko-fi.com/maksimowiczm", style = MaterialTheme.typography.bodySmall)""",
        )

    private val foodYou3Import =
        setOf(
            """<string name="error_invalid_food_you_3_database">Invalid Food You 3 database file</string>""",
            """<string name="headline_food_you_3" translatable="false">Food You 3</string>""",
            """<string name="description_restore_your_data_from_food_you_3">Restore your data from Food You 3</string>""",
            """"Failed to Food You 3 database"""",
            """tempFile.verifyFoodYou3IdentityHash().expect("Given file is a Food You 3.4.9 database")""",
        )

    // Sample data of a design preview, which the app never shows.
    private val preview = setOf("""name = "Maksimowicz",""")

    @Test
    fun `texts name the original in the credit, the donation links and the import, and nowhere else`() {
        val lines = roots.flatMap { root ->
            val texts =
                File("..", root).walk().filter { it.extension in setOf("kt", "xml", "txt", "md") }
            check(texts.any()) { "No texts in $root" }
            texts.flatMap { it.readText().replace(wrappedName, "Food You\n").lines() }
        }

        val found = lines.map { it.trim() }.filter(original::containsMatchIn).toSet()

        assertEquals(credit + donation + foodYou3Import + preview, found)
    }
}
