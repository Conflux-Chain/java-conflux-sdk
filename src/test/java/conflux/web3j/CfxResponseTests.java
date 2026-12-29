package conflux.web3j;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.web3j.crypto.Hash;
import org.web3j.protocol.Service;
import org.web3j.protocol.core.Response.Error;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CfxResponseTests {

	private static final String RAW_TX = "0xf86c0102";
	private static final String TX_HASH = Hash.sha3(RAW_TX);
	private static final String OTHER_HASH = Hash.sha3("0x1234");

	/** Answers cfx_getStatus with the given network ID and every other method with the given body. */
	private static Cfx cfx(String networkId, String body) {
		return Cfx.create(new Service(false) {
			@Override
			protected InputStream performIO(String payload) throws IOException {
				String json = payload.contains("cfx_getStatus")
						? "\"result\":{\"chainId\":\"" + networkId + "\",\"networkId\":\"" + networkId + "\"}"
						: body;
				return new ByteArrayInputStream(
						("{\"jsonrpc\":\"2.0\",\"id\":1," + json + "}").getBytes(StandardCharsets.UTF_8));
			}

			@Override
			public void close() {
			}
		});
	}

	private static String receipt(String hash) {
		return "\"result\":{\"transactionHash\":\"" + hash + "\",\"outcomeStatus\":\"0x1\"}";
	}

	@Test
	public void testSendRawTransactionReturnsLocalHash() {
		assertEquals(TX_HASH, cfx("0x1", "\"result\":\"" + TX_HASH + "\"").sendRawTransactionAndGet(RAW_TX).getTxHash());
	}

	/** A mainnet transaction with the hash that the node reports for it. */
	@Test
	public void testSendRawTransactionAcceptsHashOfRealTransaction() {
		String rawTx = "0xf875f183166900843b9aca00830438749487799b7c590833011f0b6e396377be76035e9e2880808409c0fbfb820405842711502101"
				+ "a0c4f759857d99b14d2ce244900330dd09dc9f98698f9a5287266d9cdd8b35794a"
				+ "a01f957525b8c348510f4f63d82e7c10f224af7ccc7cb92555709e15a4dae89957";
		String txHash = "0x804948e7b8c84765d3f86b515a825269eb923a421f4c971e54c41887333f4e6d";
		assertEquals(txHash, cfx("0x405", "\"result\":\"" + txHash + "\"").sendRawTransactionAndGet(rawTx).getTxHash());
	}

	@Test
	public void testSendRawTransactionRejectsOtherHash() {
		for (String result : new String[]{"\"" + OTHER_HASH + "\"", "\"not-a-hash\"", "null"}) {
			RpcException e = assertThrows(RpcException.class,
					() -> cfx("0x1", "\"result\":" + result).sendRawTransactionAndGet(RAW_TX));
			assertEquals(RpcException.CODE_UNEXPECTED_TX_HASH, e.getError().getCode());
			assertTrue(e.getMessage().contains(TX_HASH));
		}
	}

	@Test
	public void testSendRawTransactionKeepsRpcError() {
		Error error = cfx("0x1", "\"error\":{\"code\":-32602,\"message\":\"tx already exist\"}")
				.sendRawTransactionAndGet(RAW_TX).getRawError();
		assertEquals(-32602, error.getCode());
	}

	@Test
	public void testWaitForReceiptChecksHash() throws Exception {
		assertEquals(TX_HASH, cfx("0x1", receipt(TX_HASH)).waitForReceipt(TX_HASH, 1).getTransactionHash());
		assertEquals(TX_HASH, cfx("0x1", receipt(TX_HASH)).waitForReceipt(TX_HASH.substring(2), 1).getTransactionHash());
		assertThrows(RpcException.class, () -> cfx("0x1", receipt(OTHER_HASH)).waitForReceipt(TX_HASH, 1));
	}

	@Test
	public void testIntNetworkId() {
		assertEquals(1029, cfx("0x405", "").getIntNetworkId());
		assertEquals(Integer.MAX_VALUE, cfx("0x7fffffff", "").getIntNetworkId());
		assertThrows(IllegalStateException.class, () -> cfx("0xee6b2800", "").getIntNetworkId());
	}
}
