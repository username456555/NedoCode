package com.ras4ek.ras4code

import android.app.Application
import com.ras4ek.ras4code.engine.Engine
import com.ras4ek.ras4code.mcp.BuiltinMcp
import com.ras4ek.ras4code.phone.PhoneControl

/** Application-wide singletons: one opencode process and one built-in MCP server per app. */
class Ras4App : Application() {
    val engine: Engine by lazy { Engine(this) }
    val builtin: BuiltinMcp by lazy { BuiltinMcp(this) }
    /** One brain for the whole process: the agent keeps streaming in the background. */
    val brain: Brain by lazy { Brain(this) }

    override fun onCreate() {
        super.onCreate()
        PhoneControl.init(this)
    }
}
