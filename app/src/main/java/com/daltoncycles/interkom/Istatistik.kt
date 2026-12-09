package com.daltoncycles.interkom

/** WebRTC istatistiklerinden "UDP · 45 ms" gibi kisa bir ozet cikarir. */
object Istatistik {
    /** kimlik -> (tur, alanlar) */
    fun ozet(r: Map<String, Pair<String, Map<String, Any?>>>): String? {
        val secili = r.values.firstOrNull { it.first == "transport" }?.second?.get("selectedCandidatePairId") as? String
        val cift = secili?.let { r[it]?.second }
            ?: r.values.firstOrNull {
                it.first == "candidate-pair" && it.second["state"] == "succeeded" && it.second["nominated"] == true
            }?.second
            ?: return null
        val yerel = r[cift["localCandidateId"] as? String]?.second ?: return null
        val protokol = (yerel["protocol"] as? String)?.uppercase() ?: return null
        val yol = if (yerel["candidateType"] == "relay") "aktarma" else protokol
        val sure = (cift["currentRoundTripTime"] as? Number)?.toDouble()
        return if (sure != null) "$yol · ${Math.round(sure * 1000)} ms" else yol
    }

    /** Gelen sesin ortalama tampon gecikmesi (ms). Ses yoksa null. */
    fun tampon(r: Map<String, Pair<String, Map<String, Any?>>>): Int? {
        val ses = r.values.filter { it.first == "inbound-rtp" && it.second["kind"] == "audio" }.map { it.second }
        val gecikme = ses.sumOf { (it["jitterBufferDelay"] as? Number)?.toDouble() ?: 0.0 }
        val adet = ses.sumOf { (it["jitterBufferEmittedCount"] as? Number)?.toLong() ?: 0L }
        if (adet <= 0) return null
        return Math.round(gecikme / adet * 1000).toInt()
    }
}
