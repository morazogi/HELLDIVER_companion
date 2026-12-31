package com.example.helldivers2wrist_pad.systems

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnemyImageLogicTest {

    @Test
    fun slugAndPaths() {
        assertEquals("charger-behemoth", EnemyImageLogic.slug("Charger Behemoth"))
        assertEquals(
            "enemies/terminids/charger/icon.webp",
            EnemyImageLogic.iconPath("Terminids", "Charger"),
        )
        assertEquals(
            "enemies/automatons/hulk-scorcher/parts",
            EnemyImageLogic.partsDir("Automatons", "Hulk Scorcher"),
        )
    }

    @Test
    fun viewsInDisplayOrder() {
        val files = listOf("head-side.webp", "head-front.webp", "butt-rear.webp")
        assertEquals(listOf("front", "side"), EnemyImageLogic.viewsFor("Head", files))
        assertEquals(listOf("rear"), EnemyImageLogic.viewsFor("Butt", files))
        assertEquals(emptyList<String?>(), EnemyImageLogic.viewsFor("Shield", files))
    }

    @Test
    fun viewlessAndNumberedVariants() {
        val files = listOf("inner-flesh.webp", "hull-side-2.webp", "hull-side-1.webp")
        assertEquals(listOf(null), EnemyImageLogic.viewsFor("Inner Flesh", files))
        assertEquals(listOf("side"), EnemyImageLogic.viewsFor("Hull Side", files))
        assertEquals(
            "enemies/automatons/annihilator-tank/parts/hull-side-1.webp",
            EnemyImageLogic.partImagePath(
                "Automatons", "Annihilator Tank", "Hull Side", "side", files,
            ),
        )
    }

    @Test
    fun partPrefixDoesNotBleedIntoLongerPart() {
        // "Leg Armor" files must not count as views of a part named "Leg".
        val files = listOf("leg-armor-front.webp")
        assertEquals(emptyList<String?>(), EnemyImageLogic.viewsFor("Leg", files))
        assertNull(
            EnemyImageLogic.partImagePath("Terminids", "Bile Titan", "Leg", "front", files),
        )
    }
}
