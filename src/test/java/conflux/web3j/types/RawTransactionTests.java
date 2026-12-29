package conflux.web3j.types;

//import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.web3j.crypto.ECDSASignature;
import org.web3j.crypto.ECKeyPair;
import org.web3j.crypto.Hash;
import org.web3j.crypto.Sign;
import org.web3j.rlp.RlpDecoder;
import org.web3j.rlp.RlpEncoder;
import org.web3j.rlp.RlpList;
import org.web3j.rlp.RlpString;
import org.web3j.utils.Numeric;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.math.BigInteger;
import java.util.Arrays;

public class RawTransactionTests {
    @Test
    @DisplayName("Raw2930TransactionRlp encode")
    void raw2930TransactionRlpEncodeTest() {
        RawTransaction tx = new RawTransaction();
        tx.setType(RawTransaction.TYPE_2930);
        tx.setNonce(new BigInteger("100"));
        tx.setGas(new BigInteger("100"));
        tx.setGasPrice(new BigInteger("100"));
        tx.setChainId(new BigInteger("100"));
        tx.setEpochHeight(new BigInteger("100"));
        tx.setStorageLimit(new BigInteger("100"));
        tx.setValue(new BigInteger("100"));
        tx.setTo(new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1));
        tx.setData(Numeric.toHexString("Hello, World".getBytes()));

        AccessListEntry entry = new AccessListEntry();
        entry.setAddress(new CfxAddress("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1));
        entry.setStorageKeys(Arrays.asList(new String[]{"0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef"}));

        tx.setAccessList(Arrays.asList(new AccessListEntry[]{entry}));

        byte[] encoded = RlpEncoder.encode(tx.toRlp());

        assertEquals(Numeric.toHexString(encoded), "0xf8636464649419578cf3c71eab48cf810c78b5175d5c9e6ef441646464648c48656c6c6f2c20576f726c64f838f79419578cf3c71eab48cf810c78b5175d5c9e6ef441e1a01234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef", "");
    }

    @Test
    @DisplayName("Raw1559TransactionRlp encode")
    void raw1559TransactionRlpEncodeTest() {
        RawTransaction tx = new RawTransaction();
        tx.setType(RawTransaction.TYPE_1559);
        tx.setNonce(new BigInteger("100"));
        tx.setGas(new BigInteger("100"));
        tx.setMaxPriorityFeePerGas(new BigInteger("100"));
        tx.setMaxFeePerGas(new BigInteger("100"));
        tx.setChainId(new BigInteger("100"));
        tx.setEpochHeight(new BigInteger("100"));
        tx.setStorageLimit(new BigInteger("100"));
        tx.setValue(new BigInteger("100"));
        tx.setTo(new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1));
        tx.setData(Numeric.toHexString("Hello, World".getBytes()));

        AccessListEntry entry = new AccessListEntry();
        entry.setAddress(new CfxAddress("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1));
        entry.setStorageKeys(Arrays.asList(new String[]{"0x1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef"}));

        tx.setAccessList(Arrays.asList(new AccessListEntry[]{entry}));

        byte[] encoded = RlpEncoder.encode(tx.toRlp());

        assertEquals(Numeric.toHexString(encoded), "0xf864646464649419578cf3c71eab48cf810c78b5175d5c9e6ef441646464648c48656c6c6f2c20576f726c64f838f79419578cf3c71eab48cf810c78b5175d5c9e6ef441e1a01234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef", "");
    }

    @Test
    @DisplayName("CIP-1559 sign uses cfx||type prefix and allows null accessList")
    void raw1559TransactionSignTest() {
        ECKeyPair keyPair = ECKeyPair.create(new BigInteger("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", 16));
        RawTransaction tx = new RawTransaction();
        tx.setType(RawTransaction.TYPE_1559);
        tx.setNonce(BigInteger.ZERO);
        tx.setMaxPriorityFeePerGas(BigInteger.ONE);
        tx.setMaxFeePerGas(BigInteger.TEN);
        tx.setGas(BigInteger.valueOf(21000));
        tx.setTo(new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029));
        tx.setValue(BigInteger.ONE);
        tx.setStorageLimit(BigInteger.ZERO);
        tx.setEpochHeight(BigInteger.valueOf(100));
        tx.setChainId(BigInteger.valueOf(1029));
        // accessList intentionally left null

        String signedHex = tx.sign(keyPair);
        byte[] signedBytes = Numeric.hexStringToByteArray(signedHex);
        byte[] prefix = Arrays.copyOfRange(signedBytes, 0, 4);
        assertArrayEquals(new byte[]{'c', 'f', 'x', 2}, prefix);

        byte[] rlpBytes = Arrays.copyOfRange(signedBytes, 4, signedBytes.length);
        RlpList outer = (RlpList) RlpDecoder.decode(rlpBytes).getValues().get(0);
        int v = ((RlpString) outer.getValues().get(1)).asPositiveBigInteger().intValue();
        BigInteger r = ((RlpString) outer.getValues().get(2)).asPositiveBigInteger();
        BigInteger s = ((RlpString) outer.getValues().get(3)).asPositiveBigInteger();

        byte[] expectedPreimage = RawTransaction.concat(new byte[]{'c', 'f', 'x', 2}, RlpEncoder.encode(tx.toRlp()));
        BigInteger recoveredPubKey = Sign.recoverFromSignature(v, new ECDSASignature(r, s), Hash.sha3(expectedPreimage));
        assertEquals(keyPair.getPublicKey(), recoveredPubKey);
    }

    @Test
    @DisplayName("CIP-2930 sign uses cfx||type prefix and allows null accessList")
    void raw2930TransactionSignTest() {
        ECKeyPair keyPair = ECKeyPair.create(new BigInteger("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", 16));
        RawTransaction tx = new RawTransaction();
        tx.setType(RawTransaction.TYPE_2930);
        tx.setNonce(BigInteger.ONE);
        tx.setGasPrice(BigInteger.TEN);
        tx.setGas(BigInteger.valueOf(21000));
        tx.setTo(new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029));
        tx.setValue(BigInteger.ONE);
        tx.setStorageLimit(BigInteger.ZERO);
        tx.setEpochHeight(BigInteger.valueOf(100));
        tx.setChainId(BigInteger.valueOf(1029));
        // accessList intentionally left null

        String signedHex = tx.sign(keyPair);
        byte[] signedBytes = Numeric.hexStringToByteArray(signedHex);
        byte[] prefix = Arrays.copyOfRange(signedBytes, 0, 4);
        assertArrayEquals(new byte[]{'c', 'f', 'x', 1}, prefix);

        byte[] rlpBytes = Arrays.copyOfRange(signedBytes, 4, signedBytes.length);
        RlpList outer = (RlpList) RlpDecoder.decode(rlpBytes).getValues().get(0);
        int v = ((RlpString) outer.getValues().get(1)).asPositiveBigInteger().intValue();
        BigInteger r = ((RlpString) outer.getValues().get(2)).asPositiveBigInteger();
        BigInteger s = ((RlpString) outer.getValues().get(3)).asPositiveBigInteger();

        byte[] expectedPreimage = RawTransaction.concat(new byte[]{'c', 'f', 'x', 1}, RlpEncoder.encode(tx.toRlp()));
        BigInteger recoveredPubKey = Sign.recoverFromSignature(v, new ECDSASignature(r, s), Hash.sha3(expectedPreimage));
        assertEquals(keyPair.getPublicKey(), recoveredPubKey);
    }

    @Test
    @DisplayName("Sign rejects recipient address from a different network")
    void signRejectsCrossNetworkRecipientTest() {
        ECKeyPair keyPair = ECKeyPair.create(new BigInteger("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", 16));
        Address testnetRecipient = new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1);
        RawTransaction mainnetTx = RawTransaction.transfer(BigInteger.ZERO, testnetRecipient, BigInteger.ONE, BigInteger.TEN);
        mainnetTx.setGasPrice(BigInteger.ONE);
        mainnetTx.setChainId(BigInteger.valueOf(1029));

        assertThrows(IllegalArgumentException.class, () -> mainnetTx.sign(keyPair));

        mainnetTx.setChainId(BigInteger.ONE);
        assertNotNull(mainnetTx.sign(keyPair));
    }

    @Test
    @DisplayName("Sign rejects null chainId and cross-network accessList address")
    void signRejectsNullChainIdAndCrossNetworkAccessListTest() {
        ECKeyPair keyPair = ECKeyPair.create(new BigInteger("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", 16));
        Address mainnetTo = new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029);

        // Null chainId rejected
        RawTransaction nullChainTx = RawTransaction.transfer(BigInteger.ZERO, mainnetTo, BigInteger.ONE, BigInteger.TEN);
        nullChainTx.setGasPrice(BigInteger.ONE);
        nullChainTx.setChainId(null);
        assertThrows(IllegalArgumentException.class, () -> nullChainTx.sign(keyPair));

        // Cross-network accessList rejected
        RawTransaction typedTx = new RawTransaction();
        typedTx.setType(RawTransaction.TYPE_1559);
        typedTx.setNonce(BigInteger.ZERO);
        typedTx.setMaxPriorityFeePerGas(BigInteger.ONE);
        typedTx.setMaxFeePerGas(BigInteger.TEN);
        typedTx.setGas(BigInteger.valueOf(21000));
        typedTx.setTo(mainnetTo);
        typedTx.setValue(BigInteger.ONE);
        typedTx.setStorageLimit(BigInteger.ZERO);
        typedTx.setEpochHeight(BigInteger.TEN);
        typedTx.setChainId(BigInteger.valueOf(1029));

        AccessListEntry badEntry = new AccessListEntry();
        badEntry.setAddress(new CfxAddress("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1));
        typedTx.setAccessList(Arrays.asList(badEntry));
        assertThrows(IllegalArgumentException.class, () -> typedTx.sign(keyPair));
    }

    @Test
    @DisplayName("Sign rejects unknown type, mixed fee fields, priority > maxFee, and legacy accessList")
    void signValidatesTypeAndFeeFieldsTest() {
        ECKeyPair keyPair = ECKeyPair.create(new BigInteger("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", 16));
        Address mainnetTo = new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029);

        // Unknown type 3
        RawTransaction unknownTypeTx = RawTransaction.transfer(BigInteger.ZERO, mainnetTo, BigInteger.ONE, BigInteger.TEN);
        unknownTypeTx.setGasPrice(BigInteger.ONE);
        unknownTypeTx.setType(BigInteger.valueOf(3));
        assertThrows(IllegalArgumentException.class, () -> unknownTypeTx.sign(keyPair));
        assertThrows(IllegalArgumentException.class, unknownTypeTx::toRlp);

        // Mixed gasPrice + maxFeePerGas
        RawTransaction mixedFeeTx = RawTransaction.transfer(BigInteger.ZERO, mainnetTo, BigInteger.ONE, BigInteger.TEN);
        mixedFeeTx.setType(RawTransaction.TYPE_1559);
        mixedFeeTx.setGasPrice(BigInteger.ONE);
        mixedFeeTx.setMaxFeePerGas(BigInteger.TEN);
        mixedFeeTx.setMaxPriorityFeePerGas(BigInteger.ONE);
        assertThrows(IllegalArgumentException.class, () -> mixedFeeTx.sign(keyPair));

        // priority > maxFee
        RawTransaction badPriorityTx = RawTransaction.transfer(BigInteger.ZERO, mainnetTo, BigInteger.ONE, BigInteger.TEN);
        badPriorityTx.setType(RawTransaction.TYPE_1559);
        badPriorityTx.setMaxPriorityFeePerGas(BigInteger.TEN);
        badPriorityTx.setMaxFeePerGas(BigInteger.ONE);
        assertThrows(IllegalArgumentException.class, () -> badPriorityTx.sign(keyPair));

        // Legacy tx with non-empty accessList
        RawTransaction legacyWithAccessList = RawTransaction.transfer(BigInteger.ZERO, mainnetTo, BigInteger.ONE, BigInteger.TEN);
        legacyWithAccessList.setGasPrice(BigInteger.ONE);
        AccessListEntry entry = new AccessListEntry();
        entry.setAddress(new CfxAddress("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029));
        legacyWithAccessList.setAccessList(Arrays.asList(entry));
        assertThrows(IllegalArgumentException.class, () -> legacyWithAccessList.sign(keyPair));
    }

    @Test
    @DisplayName("Sign names the missing fee or access list address instead of failing with NullPointerException")
    void signRejectsMissingFieldsTest() {
        ECKeyPair keyPair = ECKeyPair.create(BigInteger.valueOf(12345));
        Address to = new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029);

        RawTransaction legacy = RawTransaction.transfer(BigInteger.ZERO, to, BigInteger.ONE, BigInteger.TEN);
        assertSignError(legacy, keyPair, "gasPrice must be set");
        legacy.setType(RawTransaction.TYPE_2930);
        assertSignError(legacy, keyPair, "gasPrice must be set");

        RawTransaction typed = RawTransaction.transfer(BigInteger.ZERO, to, BigInteger.ONE, BigInteger.TEN);
        typed.setType(RawTransaction.TYPE_1559);
        typed.setMaxFeePerGas(BigInteger.TEN);
        assertSignError(typed, keyPair, "maxPriorityFeePerGas must be set");
        typed.setMaxFeePerGas(null);
        typed.setMaxPriorityFeePerGas(BigInteger.ONE);
        assertSignError(typed, keyPair, "maxFeePerGas must be set");
        typed.setMaxFeePerGas(BigInteger.TEN);

        typed.setAccessList(Arrays.asList(new AccessListEntry()));
        assertSignError(typed, keyPair, "accessList entry and its address must not be null");
        typed.setAccessList(Arrays.asList((AccessListEntry) null));
        assertSignError(typed, keyPair, "accessList entry and its address must not be null");
    }

    private static void assertSignError(RawTransaction tx, ECKeyPair keyPair, String message) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> tx.sign(keyPair));
        assertTrue(e.getMessage().startsWith(message), e.getMessage());
    }
}
