package com.jarvisfriday.app.model

enum class ConversationTaskState {
    IDLE,
    AWAITING_WA_RECIPIENT,
    AWAITING_WA_MESSAGE,
    AWAITING_SEARCH_QUERY,
    AWAITING_APP_TEXT
}
