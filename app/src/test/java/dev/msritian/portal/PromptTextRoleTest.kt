package dev.msritian.portal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PromptTextRoleTest {
    private val titleId = 1001
    private val messageId = 1002
    private val itemId = 1003

    @Test
    fun classifiesExplicitRolesAndIgnoresUnknownOrButtonViews() {
        assertEquals(
            PromptTextRole.TITLE,
            classifyPromptTextRole(
                viewId = titleId,
                alertTitleId = titleId,
                messageId = messageId,
                isEditText = false,
                isChoiceItem = false,
                isButton = false,
            ),
        )
        assertEquals(
            PromptTextRole.MESSAGE,
            classifyPromptTextRole(
                viewId = messageId,
                alertTitleId = titleId,
                messageId = messageId,
                isEditText = false,
                isChoiceItem = false,
                isButton = false,
            ),
        )
        assertEquals(
            PromptTextRole.INPUT,
            classifyPromptTextRole(
                viewId = itemId,
                alertTitleId = titleId,
                messageId = messageId,
                isEditText = true,
                isChoiceItem = false,
                isButton = false,
            ),
        )
        assertEquals(
            PromptTextRole.CHOICE,
            classifyPromptTextRole(
                viewId = itemId,
                alertTitleId = titleId,
                messageId = messageId,
                isEditText = false,
                isChoiceItem = true,
                isButton = false,
            ),
        )
        assertNull(
            classifyPromptTextRole(
                viewId = titleId,
                alertTitleId = titleId,
                messageId = messageId,
                isEditText = false,
                isChoiceItem = false,
                isButton = true,
            ),
        )
        assertNull(
            classifyPromptTextRole(
                viewId = itemId,
                alertTitleId = titleId,
                messageId = messageId,
                isEditText = false,
                isChoiceItem = false,
                isButton = false,
            ),
        )
    }

    @Test
    fun ignoresZeroAlertTitleId() {
        assertNull(
            classifyPromptTextRole(
                viewId = 0,
                alertTitleId = 0,
                messageId = messageId,
                isEditText = false,
                isChoiceItem = false,
                isButton = false,
            ),
        )
    }
}
