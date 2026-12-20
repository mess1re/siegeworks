val checkTranslationKeys by tasks.registering {
    group = "verification"
    description = "Checks UI and message keys against the English and Russian translations."

    val sources = fileTree(rootProject.file("src")) {
        include("main/java/**/*.java", "rts/java/**/*.java")
    }
    val languages = fileTree(rootProject.file("src/main/resources/assets/${project.property("mod.id")}/lang")) {
        include("*.json")
    }
    inputs.files(sources, languages)
    outputs.upToDateWhen { false }

    // Held as plain values, because a task that reaches back into the build script cannot be
    // stored in the configuration cache.
    val sourceFiles = sources.files.toList()
    val languageFiles = languages.files.toList()
    val id = project.property("mod.id") as String

    doLast {
        val declaredPattern = Regex("\"([^\"\\\\]+)\"\\s*:")
        val declared = languageFiles.associate { file ->
            file.name to declaredPattern.findAll(file.readText())
                .map { it.groupValues[1] }
                .toSet()
        }

        val literal = Regex("Component\\.translatable\\(\\s*\"([^\"]+)\"")
        val screenButton = Regex("(?:layout\\.add\\w*|addButton)\\([^;]*?\"([a-z_]+)\"",
            RegexOption.DOT_MATCHES_ALL)
        val mapRow = Regex("row\\w*\\([A-Z_]+,\\s*\"([a-z_]+)\"")

        val used = mutableSetOf<String>()
        sourceFiles.forEach { file ->
            val text = file.readText()
            literal.findAll(text).forEach { used += it.groupValues[1] }
            if (file.name == "RecruitsSiegeCommandCategory.java") {
                screenButton.findAll(text).forEach {
                    used += "gui.$id.recruits.siege_commands.text." + it.groupValues[1]
                    used += "gui.$id.recruits.siege_commands.tooltip." + it.groupValues[1]
                }
            }
            mapRow.findAll(text).forEach {
                used += "gui.$id.rts.action." + it.groupValues[1]
                used += "gui.$id.rts.action." + it.groupValues[1] + ".hint"
            }
        }

        // Only this mod's own keys, and only whole ones: a key joined from pieces at run time turns
        // up here as its bare prefix, which no language file was ever meant to hold.
        val ours = used.filter { key ->
            (key.startsWith("gui.$id.") || key.startsWith("message.$id.") ||
                key.startsWith("siege.")) && !key.endsWith(".")
        }
        // Community translations can lag behind a release. Minecraft falls back to en_us.
        val required = setOf("en_us.json", "ru_ru.json")
        val missing = required.flatMap { language ->
            val keys = declared[language] ?: throw GradleException("Missing language file: $language")
            (ours - keys).map { key -> "$key ($language)" }
        }.sorted()
        for ((language, keys) in declared) {
            if (language in required) continue
            val fallback = ours - keys
            if (fallback.isNotEmpty()) {
                logger.warn("$language uses English for: ${fallback.sorted().joinToString()}")
            }
        }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Translation keys with no translation:" + System.lineSeparator() + "  " +
                    missing.joinToString(System.lineSeparator() + "  ")
            )
        }
    }
}

tasks.named("check") {
    dependsOn(checkTranslationKeys)
}

