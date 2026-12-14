package app.calendrimoi

import app.calendrimoi.data.BackupCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Sauvegardes successives avec la clé gardée en mémoire : toujours lisibles, jamais le même chiffré. */
class BackupCryptoTest {
    @Test fun successiveBackupsStayReadable() {
        val a = "premier contenu".toByteArray()
        val b = "second contenu, plus long".toByteArray()
        val ea = BackupCrypto.encrypt(a, "motdepasse1".toCharArray(), 1_000)
        val eb = BackupCrypto.encrypt(b, "motdepasse1".toCharArray(), 1_000)
        assertArrayEquals(a, BackupCrypto.decrypt(ea, "motdepasse1".toCharArray()))
        assertArrayEquals(b, BackupCrypto.decrypt(eb, "motdepasse1".toCharArray()))
        // Même contenu chiffré deux fois : vecteurs d'initialisation différents
        val e1 = BackupCrypto.encrypt(a, "motdepasse1".toCharArray(), 1_000)
        val e2 = BackupCrypto.encrypt(a, "motdepasse1".toCharArray(), 1_000)
        assertFalse(e1.contentEquals(e2))
    }

    @Test fun passwordChangeUsesNewKey() {
        val a = "contenu".toByteArray()
        BackupCrypto.encrypt(a, "ancienmotdepasse".toCharArray(), 1_000)
        val e = BackupCrypto.encrypt(a, "nouveaumotdepasse".toCharArray(), 1_000)
        assertArrayEquals(a, BackupCrypto.decrypt(e, "nouveaumotdepasse".toCharArray()))
        assertFalse(runCatching { BackupCrypto.decrypt(e, "ancienmotdepasse".toCharArray()) }.isSuccess)
    }
}
