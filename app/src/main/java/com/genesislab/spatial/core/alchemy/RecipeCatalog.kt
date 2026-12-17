package com.genesislab.spatial.core.alchemy

import com.genesislab.spatial.core.json.MiniJson
import com.genesislab.spatial.core.json.boolean
import com.genesislab.spatial.core.json.int
import com.genesislab.spatial.core.json.jsonArray
import com.genesislab.spatial.core.json.jsonObject
import com.genesislab.spatial.core.json.jsonString
import com.genesislab.spatial.core.json.strings
import com.genesislab.spatial.core.model.BASE_IDS
import com.genesislab.spatial.core.model.ElementCategory
import com.genesislab.spatial.core.model.ElementDef
import com.genesislab.spatial.core.model.RecipeDef
import com.genesislab.spatial.core.model.RecipeKey
import com.genesislab.spatial.core.model.WorldStage
import java.io.InputStream
import java.util.Collections

class RecipeCatalog private constructor(
    val contentVersion: Int,
    definitions: List<ElementDef>,
    val milestones: List<String>,
    val sliceCount: Int,
    val primary: List<RecipeDef>,
    val alternate: List<RecipeDef>,
) {
    val elements: Map<String, ElementDef> = Collections.unmodifiableMap(definitions.associateBy { it.id })
    val recipes: List<RecipeDef> = Collections.unmodifiableList(primary + alternate)
    private val byKey = recipes.associateBy { it.key }
    private val byResult = recipes.groupBy { it.result }.mapValues { Collections.unmodifiableList(it.value) }

    init {
        require(elements.size == definitions.size) {
            "Duplicate element id: ${definitions.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys}"
        }
        validate()
    }

    fun lookup(firstId: String, secondId: String): RecipeDef? = byKey[RecipeKey(firstId, secondId)]

    fun recipesProducing(elementId: String): List<RecipeDef> = byResult[elementId].orEmpty()

    fun nextMilestoneAfter(completedMilestones: List<String>): String? {
        require(completedMilestones == milestones.take(completedMilestones.size)) {
            "Invalid milestone prefix: $completedMilestones"
        }
        return milestones.getOrNull(completedMilestones.size)
    }

    fun validate() {
        require(contentVersion > 0) { "Invalid contentVersion: $contentVersion" }
        for ((id, element) in elements) {
            require(ID.matches(id)) { "Invalid element id: $id" }
            require(element.tier in 0..4 && element.category.ordinal == element.tier) {
                "Invalid tier/category for $id"
            }
            require(COLOR.matches(element.primaryColor) && COLOR.matches(element.accentColor)) {
                "Invalid #RRGGBB color for $id"
            }
            require(ID.matches(element.modelKey) && element.bonusWorldEffect?.matches(ID) != false) {
                "Invalid modelKey or bonusWorldEffect for $id"
            }
            require(element.descriptionZh.length <= 24) { "Description too long for $id" }
        }
        require(elements.size == 40 && elements.values.filter { it.tier == 0 }.map { it.id }.toSet() == BASE_IDS) {
            "Expected 40 elements including the four base elements"
        }
        val keys = mutableSetOf<RecipeKey>()
        for (recipe in recipes) {
            for (id in listOf(recipe.a, recipe.b, recipe.result)) {
                require(id in elements) { "Unknown element reference '$id' in $recipe" }
            }
            require(recipe.result !in BASE_IDS) { "Recipe produces base element: $recipe" }
            require(keys.add(recipe.key)) { "Duplicate unordered recipe key: ${recipe.key}" }
        }
        require(primary.size == 36 && alternate.size == 24) { "Expected 36 primary and 24 alternate recipes" }
        require(milestones == WorldStage.milestones && elements.keys.containsAll(milestones)) {
            "Invalid milestone sequence: $milestones"
        }
        checkReachable(primary, "primary")
        checkReachable(recipes, "full")
        checkAcyclic()

        require(sliceCount == 12) { "Expected sliceCount 12" }
        val opened = BASE_IDS.toMutableSet()
        for (recipe in primary.take(sliceCount)) {
            require(recipe.a in opened && recipe.b in opened && opened.add(recipe.result)) {
                "Blocked or repeated recipe in ordered slice: $recipe"
            }
        }
        require(opened.containsAll(milestones)) { "Slice misses milestones: ${milestones - opened}" }
    }

    private fun checkReachable(rules: List<RecipeDef>, label: String) {
        val reached = BASE_IDS.toMutableSet()
        do {
            val before = reached.size
            for (recipe in rules) {
                if (recipe.a in reached && recipe.b in reached) reached.add(recipe.result)
            }
        } while (before != reached.size)
        require(reached == elements.keys) { "Unreachable in $label graph: ${elements.keys - reached}" }
    }

    // Reachability accepts one producing recipe. A topological order must respect every recipe.
    private fun checkAcyclic() {
        val parents = elements.keys.associateWith { mutableSetOf<String>() }
        for ((a, b, result) in recipes) {
            parents.getValue(result).apply { add(a); add(b) }
        }
        val pending = elements.keys.toMutableSet()
        while (pending.isNotEmpty()) {
            val ready = pending.filter { parents.getValue(it).none(pending::contains) }
            require(ready.isNotEmpty()) { "Cycle in recipe graph: $pending" }
            pending.removeAll(ready.toSet())
        }
    }

    companion object {
        const val ASSET_PATH = "data/elements_recipes.json"
        private val ID = Regex("[a-z][a-z0-9_]*")
        private val COLOR = Regex("#[0-9A-F]{6}")

        /** Consumes and closes the supplied asset stream. */
        fun fromStream(input: InputStream): RecipeCatalog =
            input.use { fromJson(it.readBytes().decodeToString(throwOnInvalidSequence = true)) }

        fun fromJson(text: String): RecipeCatalog {
            val root = MiniJson.parse(text).jsonObject("catalog")
            require(root.int("schemaVersion") == 1) { "Unsupported catalog schemaVersion" }
            val elements = root["elements"].jsonArray("elements").mapIndexed { index, item ->
                val fields = item.jsonObject("elements[$index]")
                fun field(name: String) = fields[name].jsonString("elements[$index].$name")
                require("bonusWorldEffect" in fields) { "Missing bonusWorldEffect at elements[$index]" }
                val category = field("category")
                ElementDef(
                    id = field("id"),
                    nameZh = field("nameZh"),
                    nameEn = field("nameEn"),
                    tier = fields.int("tier"),
                    category = ElementCategory.entries.firstOrNull { it.name.lowercase() == category }
                        ?: throw IllegalArgumentException("Unknown category: $category"),
                    primaryColor = field("primaryColor"),
                    accentColor = field("accentColor"),
                    emissive = fields.boolean("emissive"),
                    modelKey = field("modelKey"),
                    descriptionZh = field("descriptionZh"),
                    hintClueZh = field("hintClueZh"),
                    bonusWorldEffect = fields["bonusWorldEffect"]?.jsonString("bonusWorldEffect"),
                )
            }

            fun rules(key: String): List<RecipeDef> = Collections.unmodifiableList(
                root[key].jsonArray(key).mapIndexed { index, row ->
                    val path = "$key[$index]"
                    val parts = row.jsonArray(path)
                    require(parts.size == 3) { "Expected [a,b,result] at $path" }
                    RecipeDef(
                        parts[0].jsonString(path),
                        parts[1].jsonString(path),
                        parts[2].jsonString(path),
                        isPrimary = key == "primary",
                    )
                },
            )

            return RecipeCatalog(
                contentVersion = root.int("contentVersion"),
                definitions = elements,
                milestones = Collections.unmodifiableList(root.strings("milestones")),
                sliceCount = root.int("sliceCount"),
                primary = rules("primary"),
                alternate = rules("alternate"),
            )
        }
    }
}
