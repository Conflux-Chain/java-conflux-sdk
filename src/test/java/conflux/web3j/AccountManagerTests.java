package conflux.web3j;

import conflux.web3j.crypto.Sign;
import conflux.web3j.types.Address;
import conflux.web3j.types.RawTransaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.web3j.crypto.CipherException;
import org.web3j.utils.Numeric;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
        assertTrue(am.delete(upperAddr, "test-password"));

        // After delete, signing with the previously unlocked lowercase address must fail
        assertThrows(IllegalArgumentException.class, () -> am.signMessage("hello".getBytes(), true, lowerAddr));
    }

    @Test
    public void testDeleteWithPasswordRejectsWrongPassword(@TempDir Path tempDir) throws Exception {
        AccountManager am = new AccountManager(tempDir.toString(), Address.NETWORK_ID_TESTNET);
        Address created = am.create("correct-pass");

        assertThrows(CipherException.class, () -> am.delete(created, "wrong-pass"));
        assertTrue(am.exists(created));

        assertTrue(am.delete(created, "correct-pass"));
        assertFalse(am.exists(created));
    }

    @Test
    public void testUpdateRevokesUnlockedCacheAndPreservesKeyfileOnInvalidNewPassword(@TempDir Path tempDir) throws Exception {
        AccountManager am = new AccountManager(tempDir.toString(), Address.NETWORK_ID_TESTNET);
        Address created = am.create("old-pass");
        assertTrue(am.unlock(created, "old-pass"));

        // Null newPassword must fail before deleting existing keyfile
        assertThrows(IllegalArgumentException.class, () -> am.update(created, "old-pass", null));
        assertTrue(am.exists(created));
        assertNotNull(am.exportPrivateKey(created, "old-pass"));

        // Valid update succeeds and evicts unlocked cache
        assertTrue(am.update(created, "old-pass", "new-pass"));
        assertTrue(am.exists(created));
        assertThrows(IllegalArgumentException.class, () -> am.signMessage("hello".getBytes(), true, created));
        assertThrows(CipherException.class, () -> am.signMessage("hello".getBytes(), true, created, "old-pass"));
        assertNotNull(am.signMessage("hello".getBytes(), true, created, "new-pass"));
    }

    @Test
    public void testExplicitWrongPasswordRejectedEvenWhenUnlocked(@TempDir Path tempDir) throws Exception {
        AccountManager am = new AccountManager(tempDir.toString(), Address.NETWORK_ID_TESTNET);
        Address created = am.create("correct-pass");
        assertTrue(am.unlock(created, "correct-pass"));

        // No password uses unlocked cache
        assertNotNull(am.signMessage("hello".getBytes(), true, created));
        // Wrong explicit password must still be rejected
        assertThrows(CipherException.class, () -> am.signMessage("hello".getBytes(), true, created, "wrong-pass"));
        // Correct explicit password succeeds
        assertNotNull(am.signMessage("hello".getBytes(), true, created, "correct-pass"));
    }

    @Test
    public void testImportRejectsInvalidPrivateKeys(@TempDir Path tempDir) throws Exception {
        AccountManager am = new AccountManager(tempDir.toString(), Address.NETWORK_ID_TESTNET);

        // Zero key
        assertThrows(IllegalArgumentException.class, () ->
                am.imports("0x0000000000000000000000000000000000000000000000000000000000000000", "pwd"));
        // secp256k1 curve order n
        assertThrows(IllegalArgumentException.class, () ->
                am.imports("0xfffffffffffffffffffffffffffffffebaaedce6af48a03bbfd25e8cd0364141", "pwd"));
        // Negative key
        assertThrows(IllegalArgumentException.class, () ->
                am.imports("-1", "pwd"));

        assertEquals(0, am.list().size());
    }

    @Test
    public void testSignTransactionEnforcesManagerAndSenderNetworkId(@TempDir Path tempDir) throws Exception {
        AccountManager testnetAm = new AccountManager(tempDir.toString(), Address.NETWORK_ID_TESTNET);
        Address testnetSender = testnetAm.create("pwd");
        Address mainnetTo = new Address("0x1123456789012345678901234567890123456789", Address.NETWORK_ID_MAINNET);
        Address testnetTo = new Address("0x1123456789012345678901234567890123456789", Address.NETWORK_ID_TESTNET);

        // RawTransaction.create defaults to mainnet chainId (1029)
        RawTransaction mainnetTx = RawTransaction.transfer(BigInteger.ZERO, mainnetTo, BigInteger.ONE, BigInteger.TEN);
        mainnetTx.setGasPrice(BigInteger.ONE);
        assertThrows(IllegalArgumentException.class, () -> testnetAm.signTransaction(mainnetTx, testnetSender, "pwd"));

        // Matching testnet chainId succeeds
        RawTransaction testnetTx = RawTransaction.transfer(BigInteger.ZERO, testnetTo, BigInteger.ONE, BigInteger.TEN);
        testnetTx.setGasPrice(BigInteger.ONE);
        testnetTx.setChainId(BigInteger.valueOf(Address.NETWORK_ID_TESTNET));
        assertNotNull(testnetAm.signTransaction(testnetTx, testnetSender, "pwd"));

        // Sender address with mismatched networkId is rejected
        Address mainnetSenderView = new Address(testnetSender.getHexAddress(), Address.NETWORK_ID_MAINNET);
        assertThrows(IllegalArgumentException.class, () -> testnetAm.signTransaction(testnetTx, mainnetSenderView, "pwd"));
    }

    @Test
    public void testSignMessageUsesConfluxDomainPrefix(@TempDir Path tempDir) throws Exception {
        AccountManager am = new AccountManager(tempDir.toString(), Address.NETWORK_ID_TESTNET);
        Address addr = am.create("pwd");

        byte[] msg = "hello conflux".getBytes();
        String sigHex = am.signMessage(msg, true, addr, "pwd");
        byte[] sigBytes = Numeric.hexStringToByteArray(sigHex);
        assertEquals(65, sigBytes.length);

        org.web3j.crypto.Sign.SignatureData sd = new org.web3j.crypto.Sign.SignatureData(
                sigBytes[64],
                Arrays.copyOfRange(sigBytes, 0, 32),
                Arrays.copyOfRange(sigBytes, 32, 64)
        );

        String recovered = Sign.recoverSignature(sd, Sign.getConfluxMessageHash(msg), addr.getHexAddress());
        assertEquals(addr.getHexAddress(), recovered);
    }
}
