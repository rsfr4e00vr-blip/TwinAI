package com.twinai.app.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandParserRecordingTest {
    @Test
    fun screenRecordingRequestKeepsVoiceConversationOpenForConfirmation() {
        assertTrue(VoiceCommandParser.shouldStartConversation("включи запись экрана"))
        assertTrue(VoiceCommandParser.shouldStartConversation("включай запись"))
        assertTrue(VoiceCommandParser.shouldStartConversation("начни запись"))
    }

    @Test
    fun unrelatedAgentCommandsDoNotOpenConfirmationConversation() {
        assertFalse(VoiceCommandParser.shouldStartConversation("открой Telegram"))
    }
}
