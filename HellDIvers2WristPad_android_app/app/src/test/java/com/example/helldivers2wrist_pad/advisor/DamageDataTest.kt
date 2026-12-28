package com.example.helldivers2wrist_pad.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Schema-extension tests for the 2026-12-28 wiki data import (topic 2). */
class DamageDataTest {

    @Test fun newComponentFieldsDefaultToUnknown() {
        val c = DamageComponent(
            kind = "projectile", standardDamage = 100.0, durableDamage = null,
            armorPenetration = 3, per = "per_round", confidence = "parsed_unverified",
        )
        assertNull(c.apByAngle)
        assertNull(c.element)
        assertNull(c.demo)
        assertNull(c.explosionInnerRadiusM)
        assertTrue(c.statusEffects.isEmpty())
        assertNull(c.source)
        assertNull(c.retrievedAt)
    }

    @Test fun wikiComponentCarriesAngleApAndForces() {
        // EAT-17 HEAT as retrieved from helldivers.wiki.gg on 2026-12-28.
        val eat = DamageComponent(
            kind = "projectile", label = "Rocket 75mm HEAT",
            standardDamage = 2000.0, durableDamage = 2000.0,
            armorPenetration = 6, per = "per_round",
            confidence = "wiki_retrieved_2026-12-28",
            apByAngle = listOf(6, 6, 6, 3), demo = 30, stun = 50, push = 25,
            source = "https://helldivers.wiki.gg/wiki/Module:Decodedata-Attacks/data.json",
            retrievedAt = "2026-12-28",
        )
        assertEquals(eat.armorPenetration, eat.apByAngle?.first())
        val chargerHead = EnemyPart(
            enemy = "Charger", faction = "Terminids", part = "Head", hp = 1200,
            armorValue = 4, durablePercent = 75, percentToMain = 70, fatal = true,
            explosionDamageResistancePercent = 25,
            confidence = "wiki_retrieved_2026-12-28",
            source = "https://helldivers.wiki.gg/wiki/Charger",
            mainHp = 2400, retrievedAt = "2026-12-28",
        )
        // AP6 > AV4 and durable == standard, so full 2000 through.
        assertEquals(2000.0, Breakpoints.componentDamage(eat, chargerHead)!!, 0.0)
        assertEquals(2400, chargerHead.mainHp)
        assertNull(chargerHead.constitution)
        assertNull(chargerHead.overflowPercent)
    }

    @Test fun profileProvenanceDefaultsNull() {
        val p = DamageProfile(id = "x", name = "X", parseStatus = "no_damage")
        assertNull(p.source)
        assertNull(p.retrievedAt)
        assertNull(p.gameVersion)
        assertTrue(p.components.isEmpty())
    }
}
