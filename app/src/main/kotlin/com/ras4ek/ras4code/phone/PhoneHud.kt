package com.ras4ek.ras4code.phone

/** Live snippet of the agent's reasoning and answer shown in the phone-control HUD. */
object PhoneHud {
    @Volatile var reasoning: String = ""
        private set
    @Volatile var reasoningMs: Long = 0L
        private set
    @Volatile var message: String = ""
        private set
    @Volatile var live: Boolean = false
        private set

    fun update(reasoning: String, reasoningMs: Long, message: String, live: Boolean) {
        if (this.reasoning == reasoning && this.reasoningMs == reasoningMs &&
            this.message == message && this.live == live
        ) return
        this.reasoning = reasoning
        this.reasoningMs = reasoningMs
        this.message = message
        this.live = live
        PhoneService.refreshHud()
    }
}
