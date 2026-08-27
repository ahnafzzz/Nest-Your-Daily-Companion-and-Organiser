package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.resolvedNestName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileNameTest {
    @Test fun preferredNameHasPriority() {
        assertEquals("Mina", resolvedNestName(" Mina ", "Account Name"))
    }

    @Test fun accountDisplayNameIsFallback() {
        assertEquals("Account Name", resolvedNestName(null, "Account Name"))
    }

    @Test fun emailLikeValuesAreNeverSpokenAsNames() {
        assertNull(resolvedNestName("person@example.com", "account@example.com"))
    }
}
