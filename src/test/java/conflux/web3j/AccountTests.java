package conflux.web3j;

import conflux.web3j.response.BigIntResponse;
import conflux.web3j.response.UsedGasAndCollateral;
import conflux.web3j.types.Address;
import conflux.web3j.types.RawTransaction;
import conflux.web3j.types.SendTransactionResult;
import conflux.web3j.utils.Utils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.web3j.crypto.ECKeyPair;
import org.web3j.rlp.RlpDecoder;
import org.web3j.rlp.RlpList;
import org.web3j.rlp.RlpString;
import org.web3j.utils.Numeric;

import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class AccountTests {

    private static final String DUMMY_KEY_1 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String DUMMY_KEY_2 = "1111111111111111111111111111111111111111111111111111111111111111";

    private static Cfx createStubCfx(int networkId, AtomicInteger epochCounter, AtomicInteger estimateCalls,
                                     AtomicInteger poolNonceCalls, List<String> signedTxs) {
        return (Cfx) Proxy.newProxyInstance(
                Cfx.class.getClassLoader(),
                new Class<?>[]{Cfx.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getIntNetworkId":
                            return networkId;
                        case "getChainId":
                            return BigInteger.valueOf(networkId);
                        case "getEpochNumber":
                            return new Request<BigInteger, BigIntResponse>(null, "cfx_epochNumber", BigIntResponse.class) {
                                @Override
                                public BigInteger sendAndGet() {
                                    return BigInteger.valueOf(epochCounter.getAndAdd(1000));
                                }
                            };
                        case "getGasPrice":
                            return new Request<BigInteger, BigIntResponse>(null, "cfx_gasPrice", BigIntResponse.class) {
                                @Override
                                public BigInteger sendAndGet() {
                                    return BigInteger.ONE;
                                }
                            };
                        case "txpoolNextNonce":
                            return new Request<BigInteger, BigIntResponse>(null, "txpool_nextNonce", BigIntResponse.class) {
                                @Override
                                public BigInteger sendAndGet() {
                                    if (poolNonceCalls != null) {
                                        poolNonceCalls.incrementAndGet();
                                    }
                                    return BigInteger.valueOf(5);
                                }
                            };
                        case "estimateGasAndCollateral":
                            return new Request<UsedGasAndCollateral, UsedGasAndCollateral.Response>(null, "cfx_estimateGasAndCollateral", UsedGasAndCollateral.Response.class) {
                                @Override
                                public UsedGasAndCollateral sendAndGet() {
                                    if (estimateCalls != null) {
                                        estimateCalls.incrementAndGet();
                                    }
                                    UsedGasAndCollateral est = new UsedGasAndCollateral();
                                    est.setGasUsed("0x20000");
                                    est.setGasLimit("0x30d40");
                                    est.setStorageCollateralized("0x64");
                                    return est;
                                }
                            };
                        case "sendRawTransactionAndGet":
                            if (signedTxs != null) {
                                signedTxs.add((String) args[0]);
                            }
                            return new SendTransactionResult("0xabababababababababababababababababababababababababababababababab");
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                }
        );
    }

    @Test
    public void testJsonSerializationExcludesPrivateKeyAndPoolNonce() {
        AtomicInteger poolCalls = new AtomicInteger(0);
        Cfx cfx = createStubCfx(1029, new AtomicInteger(1000), null, poolCalls, null);
        Account account = Account.create(cfx, DUMMY_KEY_1);

        String json = Utils.jsonStringify(account);
        assertFalse(json.contains("privateKey"));
        assertFalse(json.contains(DUMMY_KEY_1.substring(1)));
        assertFalse(json.contains("poolNonce"));
        assertEquals(0, poolCalls.get());
    }

    @Test
    public void testConstructorRejectsMismatchedAddressAndKeyPair() {
        Cfx cfx = createStubCfx(1029, new AtomicInteger(1000), null, null, null);
        Account acct1 = Account.create(cfx, DUMMY_KEY_1);
        Account acct2 = Account.create(cfx, DUMMY_KEY_2);
        ECKeyPair kp1 = ECKeyPair.create(new BigInteger(DUMMY_KEY_1, 16));

        assertThrows(IllegalArgumentException.class, () -> new Account(cfx, acct2.getAddress(), kp1));
        assertThrows(IllegalArgumentException.class, () -> Account.create(cfx, "0x0"));
        assertEquals(acct1.getAddress(), new Account(cfx, acct1.getAddress(), kp1).getAddress());
    }

    @Test
    public void testUnlockRejectsNetworkMismatch(@TempDir Path tempDir) throws Exception {
        AccountManager testnetAm = new AccountManager(tempDir.toString(), Address.NETWORK_ID_TESTNET);
        Address testnetAddr = testnetAm.create("pwd");
        Cfx mainnetCfx = createStubCfx(Address.NETWORK_ID_MAINNET, new AtomicInteger(1000), null, null, null);

        assertThrows(IllegalArgumentException.class, () -> Account.unlock(mainnetCfx, testnetAm, testnetAddr, "pwd"));
    }

    @Test
    public void testOptionReuseDoesNotCarryDefaultsAndPreservesPartialExplicitLimits() {
        AtomicInteger epochCounter = new AtomicInteger(1000);
        AtomicInteger estimateCalls = new AtomicInteger(0);
        Cfx cfx = createStubCfx(1029, epochCounter, estimateCalls, null, null);

        Address from = Account.create(cfx, DUMMY_KEY_1).getAddress();
        Address userTo = new Address("0x1123456789012345678901234567890123456789", 1029);
        Address contractTo = new Address("0x824df34537b198d9955c01c4e5a2a68733707b4f", 1029);

        // Reusing Option across plain transfer and contract call must re-estimate and refresh epoch
        Account.Option sharedOption = new Account.Option();
        RawTransaction tx1 = sharedOption.buildTx(cfx, from, BigInteger.ZERO, userTo, null);
        assertEquals(CfxUnit.DEFAULT_GAS_LIMIT, tx1.getGas());
        assertEquals(BigInteger.ZERO, tx1.getStorageLimit());
        assertEquals(BigInteger.valueOf(1000), tx1.getEpochHeight());
        assertEquals(0, estimateCalls.get());

        RawTransaction tx2 = sharedOption.buildTx(cfx, from, BigInteger.ONE, contractTo, "0xa9059cbb");
        assertEquals(BigInteger.valueOf(200000), tx2.getGas());
        assertEquals(BigInteger.valueOf(130), tx2.getStorageLimit());
        assertEquals(BigInteger.valueOf(2000), tx2.getEpochHeight());
        assertEquals(1, estimateCalls.get());

        // Single explicit gasLimit or storageLimit on plain transfer must not be overwritten
        RawTransaction txExplicitGas = new Account.Option().withGasLimit(99999).buildTx(cfx, from, BigInteger.ZERO, userTo, null);
        assertEquals(BigInteger.valueOf(99999), txExplicitGas.getGas());
        assertEquals(BigInteger.ZERO, txExplicitGas.getStorageLimit());

        RawTransaction txExplicitStorage = new Account.Option().withStorageLimit(777).buildTx(cfx, from, BigInteger.ZERO, userTo, null);
        assertEquals(CfxUnit.DEFAULT_GAS_LIMIT, txExplicitStorage.getGas());
        assertEquals(BigInteger.valueOf(777), txExplicitStorage.getStorageLimit());
    }

    @Test
    public void testAmnAccountUsesAutoManagedNonceAcrossRapidTransfers() throws Exception {
        AtomicInteger poolNonceCalls = new AtomicInteger(0);
        List<String> signedTxs = new ArrayList<>();
        Cfx cfx = createStubCfx(1029, new AtomicInteger(1000), null, poolNonceCalls, signedTxs);

        ECKeyPair kp = ECKeyPair.create(new BigInteger(DUMMY_KEY_1, 16));
        Address from = Account.create(cfx, DUMMY_KEY_1).getAddress();
        Address to = new Address("0x1123456789012345678901234567890123456789", 1029);

        AMNAccount amn = new AMNAccount(cfx, from, kp);
        assertEquals(BigInteger.valueOf(5), amn.getNonce());
        assertEquals(1, poolNonceCalls.get());

        amn.transfer(to, BigInteger.ONE);
        amn.transfer(to, BigInteger.valueOf(2));

        // Pool nonce should only be fetched once during construction
        assertEquals(1, poolNonceCalls.get());
        assertEquals(BigInteger.valueOf(7), amn.getNonce());
        assertEquals(2, signedTxs.size());

        BigInteger nonce1 = extractLegacyNonce(signedTxs.get(0));
        BigInteger nonce2 = extractLegacyNonce(signedTxs.get(1));
        assertEquals(BigInteger.valueOf(5), nonce1);
        assertEquals(BigInteger.valueOf(6), nonce2);
    }

    @Test
    public void testConstructorRejectsMismatchedPublicKeyAndNetworkMismatch() {
        Cfx mainnetCfx = createStubCfx(Address.NETWORK_ID_MAINNET, new AtomicInteger(1000), null, null, null);
        ECKeyPair kp1 = ECKeyPair.create(new BigInteger(DUMMY_KEY_1, 16));
        ECKeyPair kp2 = ECKeyPair.create(new BigInteger(DUMMY_KEY_2, 16));
        Address addr2Mainnet = Account.create(mainnetCfx, DUMMY_KEY_2).getAddress();
        Address addr1Testnet = new Address(Account.create(mainnetCfx, DUMMY_KEY_1).getHexAddress(), Address.NETWORK_ID_TESTNET);

        // Private key 1 paired with public key 2 must be rejected
        ECKeyPair mismatchedPair = new ECKeyPair(kp1.getPrivateKey(), kp2.getPublicKey());
        assertThrows(IllegalArgumentException.class, () -> new Account(mainnetCfx, addr2Mainnet, mismatchedPair));

        // Testnet address with mainnet Cfx must be rejected
        assertThrows(IllegalArgumentException.class, () -> new Account(mainnetCfx, addr1Testnet, kp1));
    }

    @Test
    public void testOfflineUnlockRejectsAddressManagerNetworkMismatch(@TempDir Path tempDir) throws Exception {
        AccountManager mainnetAm = new AccountManager(tempDir.toString(), Address.NETWORK_ID_MAINNET);
        Address mainnetAddr = mainnetAm.create("pwd");
        Address testnetAddr = new Address(mainnetAddr.getHexAddress(), Address.NETWORK_ID_TESTNET);

        assertThrows(IllegalArgumentException.class, () -> Account.unlock(null, mainnetAm, testnetAddr, "pwd"));
    }

    @Test
    public void testAmnAccountResyncsNonceOnDuplicateTx() throws Exception {
        AtomicInteger poolNonce = new AtomicInteger(5);
        AtomicInteger poolNonceCalls = new AtomicInteger(0);
        Cfx cfx = (Cfx) Proxy.newProxyInstance(
                Cfx.class.getClassLoader(),
                new Class<?>[]{Cfx.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getIntNetworkId":
                            return Address.NETWORK_ID_MAINNET;
                        case "txpoolNextNonce":
                            return new Request<BigInteger, BigIntResponse>(null, "txpool_nextNonce", BigIntResponse.class) {
                                @Override
                                public BigInteger sendAndGet() {
                                    poolNonceCalls.incrementAndGet();
                                    return BigInteger.valueOf(poolNonce.get());
                                }
                            };
                        case "sendRawTransactionAndGet":
                            return new SendTransactionResult(new org.web3j.protocol.core.Response.Error(-32000, "tx already exist"));
                        default:
                            throw new UnsupportedOperationException("Unexpected Cfx call: " + method.getName());
                    }
                }
        );

        ECKeyPair kp = ECKeyPair.create(new BigInteger(DUMMY_KEY_1, 16));
        Address from = Account.create(cfx, DUMMY_KEY_1).getAddress();
        AMNAccount amn = new AMNAccount(cfx, from, kp);
        assertEquals(BigInteger.valueOf(5), amn.getNonce());

        // Pool already advanced to 6; rebroadcasting returns TxAlreadyExists
        poolNonce.set(6);
        amn.send("0xdeadbeef");
        assertEquals(BigInteger.valueOf(6), amn.getNonce());
        assertEquals(2, poolNonceCalls.get());

        // Rebroadcasting again when pool is still at 6 must NOT increment to 7
        amn.send("0xdeadbeef");
        assertEquals(BigInteger.valueOf(6), amn.getNonce());
        assertEquals(3, poolNonceCalls.get());
    }

    private static BigInteger extractLegacyNonce(String signedTxHex) {
        RlpList outer = (RlpList) RlpDecoder.decode(Numeric.hexStringToByteArray(signedTxHex)).getValues().get(0);
        RlpList innerTx = (RlpList) outer.getValues().get(0);
        return ((RlpString) innerTx.getValues().get(0)).asPositiveBigInteger();
    }

    @Test
    public void testSignRejectsTransactionOfAnotherNetwork() throws Exception {
        Cfx cfx = createStubCfx(1, new AtomicInteger(), new AtomicInteger(), null, new ArrayList<>());
        Account account = Account.create(cfx, DUMMY_KEY_1);

        RawTransaction tx = RawTransaction.create(BigInteger.ZERO, BigInteger.valueOf(21000), null,
                BigInteger.ZERO, BigInteger.ZERO, BigInteger.ONE, "0x");
        tx.setGasPrice(BigInteger.ONE);

        // RawTransaction.create defaults to mainnet
        assertThrows(IllegalArgumentException.class, () -> account.sign(tx));
        tx.setChainId(null);
        assertThrows(IllegalArgumentException.class, () -> account.sign(tx));
        tx.setChainId(BigInteger.ONE);
        assertEquals(tx.sign(ECKeyPair.create(Numeric.toBigInt(DUMMY_KEY_1))), account.sign(tx));
    }
}
