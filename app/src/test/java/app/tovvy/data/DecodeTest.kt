package app.tovvy.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class DecodeTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Test fun tipsListDecodes() {
        val body = """{"items":[{"id":"a","type":"late_night_food","title":"4 late-night food orders, ₹1,640","body":"b",
            "action":"Cook 2 of them","saving_minor":62000,"state":"new","week":"2026-12-28",
            "created_at":"2026-12-28T01:33:41+05:30","facts":{"swap":2,"count":4,"total":"₹1,640"}}],
            "muted":[],"types":["late_night_food"]}"""
        assertEquals(1, json.decodeFromString<TipsList>(body).items.size)
    }

    @Test fun chatDecodes() {
        val body = """{"answer":"Your biggest Other payments in December 2026 so far: SHARMA TRADERS ₹90,000 on 3 Dec.",
            "intent":"top_payments","phrased_by":"template","facts":{"total":"₹1,47,800","payments":4},
            "items":[{"id":"t1","occurred_at":"2026-12-03T12:00:00+05:30","payee":"SHARMA TRADERS",
            "amount_minor":9000000,"user_share_minor":null,"direction":"debit","category":"unknown",
            "category_label":"Other"},{"id":"t2","occurred_at":"2026-12-09T12:00:00+05:30","payee":null,
            "amount_minor":1250000,"category":"unknown"}]}"""
        val out = json.decodeFromString<ChatOut>(body)
        assertEquals(2, out.items.size)
        assertEquals(9000000L, out.items[0].amount_minor)
        assertEquals(null, out.items[1].payee)
    }

    @Test fun chatProposalAndActionDecode() {
        val body = """{"answer":"Tap Confirm to put Landing Site under Entertainment.","intent":"agent",
            "phrased_by":"llm","facts":{"tools":["propose_recategorise"]},"items":[],
            "proposal":{"id":"p1","kind":"recategorise","summary":"Put all LANDING SITE payments under Entertainment, including future ones.",
            "items":[{"id":"t1","occurred_at":"2026-12-07T21:00:00+05:30","payee":"LANDING SITE","amount_minor":150000,
            "user_share_minor":null,"direction":"debit","category":"unknown","category_label":"Other"}],
            "payments_count":3,"total_minor":300000,"category":"entertainment","expires_at":"2026-12-20T18:15:00+05:30"}}"""
        val out = json.decodeFromString<ChatOut>(body)
        assertEquals(3, out.proposal?.payments_count)
        assertEquals(300000L, out.proposal?.total_minor)
        assertEquals(null, json.decodeFromString<ChatOut>("""{"answer":"a","intent":"unknown","proposal":null}""").proposal)
        val done = json.decodeFromString<ChatActionOut>("""{"proposal_id":"p1","kind":"recategorise",
            "message":"Done. Moved 3 payments from LANDING SITE to Entertainment. Future ones will follow.","changed":3,
            "rule_ids":["r1"],"split_id":null,"settlement_id":null,"can_undo":true}""")
        assertEquals(listOf("r1"), done.rule_ids)
    }
}
