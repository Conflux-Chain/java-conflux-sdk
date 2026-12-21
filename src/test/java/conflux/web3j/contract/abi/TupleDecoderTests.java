package conflux.web3j.contract.abi;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class TupleDecoderTests {

    private static String words(long... values) {
        StringBuilder encoded = new StringBuilder("0x");
        for (long value : values) {
            encoded.append(String.format("%064x", value));
        }
        return encoded.toString();
    }

    @Test
    public void testDecodeDynamicArray() {
        TupleDecoder[] tuples = TupleDecoder.decodeDynamicArray(words(32, 2, 1, 2, 3, 4));
        assertEquals(2, tuples.length);
        assertEquals(BigInteger.valueOf(1), tuples[0].nextUint256());
        assertEquals(BigInteger.valueOf(2), tuples[0].nextUint256());
        assertEquals(BigInteger.valueOf(3), tuples[1].nextUint256());
        assertEquals(BigInteger.valueOf(4), tuples[1].nextUint256());
    }

    @Test
    public void testDecodeEmptyDynamicArray() {
        assertEquals(0, TupleDecoder.decodeDynamicArray(words(32, 0)).length);
    }

    @Test
    public void testDeclaredLengthBeyondDataRejected() {
        assertThrows(RuntimeException.class, () -> TupleDecoder.decodeDynamicArray(words(32, 100_000_000)));
        assertThrows(RuntimeException.class, () -> TupleDecoder.decodeDynamicArray(words(32, 3, 1, 2)));
        assertThrows(RuntimeException.class, () -> TupleDecoder.decodeDynamicArray(words(32, Long.MAX_VALUE, 1)));
    }
}
