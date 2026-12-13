package com.example.parsley.session

import java.util.UUID

class SessionManager {
    val sessionId: String = UUID.randomUUID().toString()
}
