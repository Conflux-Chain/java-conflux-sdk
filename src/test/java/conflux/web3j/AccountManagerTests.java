package conflux.web3j;

import conflux.web3j.types.Address;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AccountManagerTests {

    @Test
    public void testDeleteEvictsUnlockedKeyCaseInsensitivelyAndSetsOwnerOnlyPermissions(@TempDir Path tempDir) throws Exception {
        AccountManager am = new AccountManager(tempDir.toString(), Address.NETWORK_ID_TESTNET);
        Address created = am.create("test-password");

        // Verify keystore file has 0600 permissions on POSIX filesystems
        List<Path> keyfiles = Files.list(tempDir).collect(Collectors.toList());
        assertEquals(1, keyfiles.size());
        try {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(keyfiles.get(0));
            assertEquals("rw-------", PosixFilePermissions.toString(perms));
        } catch (UnsupportedOperationException ignored) {
            // Non-POSIX filesystem
        }

        // Unlock using lowercase hex address, then delete using uppercase hex address
        Address lowerAddr = new Address(created.getHexAddress().toLowerCase(), Address.NETWORK_ID_TESTNET);
        Address upperAddr = new Address("0x" + created.getHexAddress().substring(2).toUpperCase(), Address.NETWORK_ID_TESTNET);

        assertTrue(am.unlock(lowerAddr, "test-password"));
        assertTrue(am.delete(upperAddr));

        // After delete, signing with the previously unlocked lowercase address must fail
        assertThrows(IllegalArgumentException.class, () -> am.signMessage("hello".getBytes(), true, lowerAddr));
    }
}
