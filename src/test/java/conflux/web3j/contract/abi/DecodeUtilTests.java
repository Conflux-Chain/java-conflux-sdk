package conflux.web3j.contract.abi;

import java.math.BigInteger;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.web3j.abi.TypeReference;
import org.web3j.abi.datatypes.DynamicArray;
import org.web3j.abi.datatypes.generated.Uint256;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DecodeUtilTests {

	private static final TypeReference<DynamicArray<Uint256>> UINTS = new TypeReference<DynamicArray<Uint256>>() {};

	private static String encode(BigInteger... words) {
		StringBuilder sb = new StringBuilder("0x");
		for (BigInteger word : words) {
			sb.append(String.format("%064x", word));
		}
		return sb.toString();
	}

	private static BigInteger n(long value) {
		return BigInteger.valueOf(value);
	}

	@Test
	public void testDecodeDynamicArray() {
		List<Uint256> decoded = DecodeUtil.decode(encode(n(32), n(2), n(111), n(222)), UINTS);
		assertEquals(2, decoded.size());
		assertEquals(n(111), decoded.get(0).getValue());
		assertEquals(n(222), decoded.get(1).getValue());

		assertTrue(DecodeUtil.decode(encode(n(32), n(0)), UINTS).isEmpty());
		assertNull(DecodeUtil.decode("0x", UINTS));
	}

	@Test
	public void testDecodeDynamicArrayAtLaterOffset() {
		List<Uint256> decoded = DecodeUtil.decode(encode(n(64), n(0), n(1), n(7)), UINTS);
		assertEquals(1, decoded.size());
		assertEquals(n(7), decoded.get(0).getValue());
	}

	@Test
	public void testRejectLengthAboveData() {
		BigInteger[] lengths = {n(3), n(100_000_000), n(Integer.MAX_VALUE), BigInteger.ONE.shiftLeft(32),
				BigInteger.ONE.shiftLeft(255)};
		for (BigInteger length : lengths) {
			assertThrows(RuntimeException.class,
					() -> DecodeUtil.decode(encode(n(32), length, n(111), n(222)), UINTS));
		}
	}

	@Test
	public void testRejectOffsetAboveData() {
		BigInteger[] offsets = {n(96), n(Integer.MAX_VALUE), BigInteger.ONE.shiftLeft(255)};
		for (BigInteger offset : offsets) {
			assertThrows(RuntimeException.class, () -> DecodeUtil.decode(encode(offset, n(1), n(1)), UINTS));
		}
		assertThrows(RuntimeException.class, () -> DecodeUtil.decode("0x20", UINTS));
	}
}
