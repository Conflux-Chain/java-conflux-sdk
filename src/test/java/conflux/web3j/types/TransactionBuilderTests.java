package conflux.web3j.types;

import conflux.web3j.Cfx;
import conflux.web3j.Request;
import conflux.web3j.response.BigIntResponse;
import conflux.web3j.response.Block;
import conflux.web3j.response.UsedGasAndCollateral;
import org.junit.jupiter.api.Test;
import org.web3j.crypto.ECKeyPair;

import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class TransactionBuilderTests {

    private static Cfx createStubCfx(AtomicInteger nonceCounter, BigInteger nodePriorityFee, BigInteger nodeBaseFee) {
        return (Cfx) Proxy.newProxyInstance(
                Cfx.class.getClassLoader(),
                new Class<?>[]{Cfx.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getChainId":
                            return BigInteger.valueOf(1029);
                        case "getNonce":
                            return new Request<BigInteger, BigIntResponse>(null, "cfx_getNextNonce", BigIntResponse.class) {
                                @Override
                                public BigInteger sendAndGet() {
                                    return BigInteger.valueOf(nonceCounter.getAndIncrement());
                                }
                            };
                        case "getGasPrice":
                            return new Request<BigInteger, BigIntResponse>(null, "cfx_gasPrice", BigIntResponse.class) {
                                @Override
                                public BigInteger sendAndGet() {
                                    return BigInteger.valueOf(10);
                                }
                            };
                        case "getMaxPriorityFeePerGas":
                            return new Request<BigInteger, BigIntResponse>(null, "cfx_maxPriorityFeePerGas", BigIntResponse.class) {
                                @Override
                                public BigInteger sendAndGet() {
                                    return nodePriorityFee;
                                }
                            };
                        case "getBlockByEpoch":
                            return new Request<Optional<Block>, Block.Response>(null, "cfx_getBlockByEpochNumber", Block.Response.class) {
                                @Override
                                public Optional<Block> sendAndGet() {
                                    Block block = new Block();
                                    block.setBaseFeePerGas("0x" + nodeBaseFee.toString(16));
                                    return Optional.of(block);
                                }
                            };
                        case "getEpochNumber":
                            return new Request<BigInteger, BigIntResponse>(null, "cfx_epochNumber", BigIntResponse.class) {
                                @Override
                                public BigInteger sendAndGet() {
                                    return BigInteger.valueOf(100);
                                }
                            };
                        case "estimateGasAndCollateral":
                            return new Request<UsedGasAndCollateral, UsedGasAndCollateral.Response>(null, "cfx_estimateGasAndCollateral", UsedGasAndCollateral.Response.class) {
                                @Override
                                public UsedGasAndCollateral sendAndGet() {
                                    UsedGasAndCollateral est = new UsedGasAndCollateral();
                                    est.setGasUsed("0x186a0"); // 100000
                                    est.setGasLimit("0x208d5"); // 133333
                                    est.setStorageCollateralized("0x64"); // 100
                                    return est;
                                }
                            };
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                }
        );
    }

    @Test
    public void testBuildReturnsIndependentCopiesAndRefreshesDefaults() {
        AtomicInteger nonceCounter = new AtomicInteger(5);
        Cfx cfx = createStubCfx(nonceCounter, BigInteger.ONE, BigInteger.TEN);

        Address from = new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029);
        Address alice = new Address("0x1111111111111111111111111111111111111111", 1029);
        Address bob = new Address("0x1888888888888888888888888888888888888888", 1029);

        TransactionBuilder builder = new TransactionBuilder(from)
                .withTo(alice)
                .withValue(BigInteger.valueOf(100));

        RawTransaction tx1 = builder.build(cfx);
        RawTransaction tx2 = builder.withTo(bob).withValue(BigInteger.valueOf(999)).build(cfx);

        assertNotSame(tx1, tx2);
        assertEquals(alice, tx1.getTo());
        assertEquals(BigInteger.valueOf(100), tx1.getValue());
        assertEquals(BigInteger.valueOf(5), tx1.getNonce());

        assertEquals(bob, tx2.getTo());
        assertEquals(BigInteger.valueOf(999), tx2.getValue());
        assertEquals(BigInteger.valueOf(6), tx2.getNonce());
    }

    @Test
    public void testBuildUsesGasLimitFromEstimation() {
        Cfx cfx = createStubCfx(new AtomicInteger(1), BigInteger.ONE, BigInteger.TEN);
        Address from = new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029);
        Address to = new Address("0x1111111111111111111111111111111111111111", 1029);

        RawTransaction tx = new TransactionBuilder(from).withTo(to).build(cfx);
        assertEquals(BigInteger.valueOf(133333), tx.getGas());
        assertEquals(BigInteger.valueOf(130), tx.getStorageLimit());
    }

    @Test
    public void testBuildValidatesFeeFieldsAndClampsAutoPriorityFee() {
        BigInteger gDrip = BigInteger.valueOf(1_000_000_000L);
        Cfx cfx = createStubCfx(new AtomicInteger(1), gDrip.multiply(BigInteger.valueOf(5)), gDrip.multiply(BigInteger.valueOf(50)));
        Address from = new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029);
        Address to = new Address("0x1111111111111111111111111111111111111111", 1029);

        // Mixing gasPrice with maxPriorityFeePerGas must throw
        TransactionBuilder mixed = new TransactionBuilder(from)
                .withTo(to)
                .withGasPrice(gDrip.multiply(BigInteger.valueOf(2)))
                .withMaxPriorityFeePerGas(gDrip);
        assertThrows(IllegalArgumentException.class, () -> mixed.build(cfx));

        // Explicit priority > maxFee must throw
        TransactionBuilder badPair = new TransactionBuilder(from)
                .withTo(to)
                .withMaxFeePerGas(gDrip.multiply(BigInteger.valueOf(3)))
                .withMaxPriorityFeePerGas(gDrip.multiply(BigInteger.valueOf(9)));
        assertThrows(IllegalArgumentException.class, () -> badPair.build(cfx));

        // Auto-fetched priority (5 GDrip) clamped to explicit maxFee (3 GDrip)
        RawTransaction clamped = new TransactionBuilder(from)
                .withTo(to)
                .withMaxFeePerGas(gDrip.multiply(BigInteger.valueOf(3)))
                .build(cfx);
        assertEquals(gDrip.multiply(BigInteger.valueOf(3)), clamped.getMaxPriorityFeePerGas());
        assertEquals(gDrip.multiply(BigInteger.valueOf(3)), clamped.getMaxFeePerGas());

        // Unknown type rejected
        TransactionBuilder unknownType = new TransactionBuilder(from)
                .withTo(to)
                .withType(BigInteger.valueOf(3));
        assertThrows(IllegalArgumentException.class, () -> unknownType.build(cfx));
    }

    private static final Address FROM = new Address("0x19578cf3c71eab48cf810c78b5175d5c9e6ef441", 1029);
    private static final Address TO = new Address("0x1111111111111111111111111111111111111111", 1029);
    private static final ECKeyPair KEY_PAIR = ECKeyPair.create(BigInteger.valueOf(12345));

    private static AccessListEntry accessListEntry(String storageKey) {
        AccessListEntry entry = new AccessListEntry();
        entry.setAddress(new CfxAddress("0x8888888888888888888888888888888888888888", 1029));
        entry.setStorageKeys(new ArrayList<>(Collections.singletonList(storageKey)));
        return entry;
    }

    @Test
    public void testBuildRejectsFeeOfAnotherType() {
        AtomicInteger nonceCounter = new AtomicInteger(1);
        Cfx cfx = createStubCfx(nonceCounter, BigInteger.ONE, BigInteger.TEN);

        TransactionBuilder gasPriceOn1559 = new TransactionBuilder(FROM).withTo(TO)
                .withType(RawTransaction.TYPE_1559).withGasPrice(BigInteger.TEN);
        assertThrows(IllegalArgumentException.class, () -> gasPriceOn1559.build(cfx));

        for (BigInteger type : new BigInteger[]{null, RawTransaction.TYPE_LEGACY, RawTransaction.TYPE_2930}) {
            TransactionBuilder maxFee = new TransactionBuilder(FROM).withTo(TO)
                    .withMaxFeePerGas(BigInteger.TEN).withType(type);
            assertThrows(IllegalArgumentException.class, () -> maxFee.build(cfx));
            TransactionBuilder priorityFee = new TransactionBuilder(FROM).withTo(TO)
                    .withMaxPriorityFeePerGas(BigInteger.TEN).withType(type);
            assertThrows(IllegalArgumentException.class, () -> priorityFee.build(cfx));
        }

        // rejected before the node is asked for defaults
        assertEquals(1, nonceCounter.get());
    }

    @Test
    public void testBuildSelectsTypeForAccessList() {
        Cfx cfx = createStubCfx(new AtomicInteger(1), BigInteger.ONE, BigInteger.TEN);
        String key = "0x" + String.join("", Collections.nCopies(32, "01"));

        RawTransaction inferred = new TransactionBuilder(FROM).withTo(TO)
                .withAccessList(Arrays.asList(accessListEntry(key))).build(cfx);
        assertEquals(RawTransaction.TYPE_2930, inferred.getType());
        inferred.sign(KEY_PAIR);

        RawTransaction type1559 = new TransactionBuilder(FROM).withTo(TO).withMaxFeePerGas(BigInteger.TEN)
                .withAccessList(Arrays.asList(accessListEntry(key))).build(cfx);
        assertEquals(RawTransaction.TYPE_1559, type1559.getType());
        type1559.sign(KEY_PAIR);

        RawTransaction empty = new TransactionBuilder(FROM).withTo(TO)
                .withAccessList(new ArrayList<>()).build(cfx);
        assertNull(empty.getType());
        empty.sign(KEY_PAIR);

        TransactionBuilder legacy = new TransactionBuilder(FROM).withTo(TO).withType(RawTransaction.TYPE_LEGACY)
                .withAccessList(Arrays.asList(accessListEntry(key)));
        assertThrows(IllegalArgumentException.class, () -> legacy.build(cfx));

        TransactionBuilder noAddress = new TransactionBuilder(FROM).withTo(TO)
                .withAccessList(Arrays.asList(new AccessListEntry()));
        assertThrows(IllegalArgumentException.class, () -> noAddress.build(cfx));
        TransactionBuilder nullEntry = new TransactionBuilder(FROM).withTo(TO)
                .withAccessList(Collections.singletonList(null));
        assertThrows(IllegalArgumentException.class, () -> nullEntry.build(cfx));
    }

    @Test
    public void testBuildCopiesAccessListEntries() {
        Cfx cfx = createStubCfx(new AtomicInteger(1), BigInteger.ONE, BigInteger.TEN);
        String key = "0x" + String.join("", Collections.nCopies(32, "01"));
        String otherKey = "0x" + String.join("", Collections.nCopies(32, "02"));
        AccessListEntry source = accessListEntry(key);

        TransactionBuilder builder = new TransactionBuilder(FROM).withTo(TO)
                .withNonce(BigInteger.ONE).withAccessList(Arrays.asList(source));
        RawTransaction tx1 = builder.build(cfx);
        RawTransaction tx2 = builder.build(cfx);
        String signed = tx2.sign(KEY_PAIR);

        CfxAddress otherAddress = new CfxAddress("0x8999999999999999999999999999999999999999", 1029);
        tx1.getAccessList().get(0).setAddress(otherAddress);
        tx1.getAccessList().get(0).getStorageKeys().set(0, otherKey);
        source.setAddress(otherAddress);
        source.getStorageKeys().add(otherKey);

        assertEquals(signed, tx2.sign(KEY_PAIR));
    }
}
