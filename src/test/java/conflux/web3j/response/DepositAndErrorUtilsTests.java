package conflux.web3j.response;

import com.fasterxml.jackson.databind.JsonNode;
import conflux.web3j.types.SendTransactionError;
import conflux.web3j.utils.Utils;
import org.junit.jupiter.api.Test;
import org.web3j.protocol.core.Response.Error;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class DepositAndErrorUtilsTests {

    @Test
    public void testDepositInfoParsesHexDepositTime() {
        DepositInfo info = new DepositInfo();
        info.setDepositTime("0x30d40");
        assertEquals(200000L, info.getDepositTime());

        info.setDepositTime("12345");
        assertEquals(12345L, info.getDepositTime());

        info.setDepositTime("0x10000000000000000");
        assertThrows(ArithmeticException.class, info::getDepositTime);
    }

    @Test
    public void testSendTransactionErrorMatchesMessageAndChainIdMismatch() {
        Error chainIdErr = new Error(-32602, "Invalid parameters: tx");
        chainIdErr.setData("\"ChainIdMismatch { expected: 10, got: 1029, space: Native }\"");
        assertEquals(SendTransactionError.InvalidChainId, SendTransactionError.parse(chainIdErr));

        Error messageOnlyErr = new Error(-32602, "tx already exist");
        assertEquals(SendTransactionError.TxAlreadyExists, SendTransactionError.parse(messageOnlyErr));
    }

    @Test
    public void testUtilsJsonStringifyFallbackIsValidJson() throws Exception {
        Object unserializable = new Object() {
            @Override
            public String toString() {
                return "custom \"quoted\" value";
            }
        };
        String json = Utils.jsonStringify(unserializable);
        JsonNode node = Utils.getObjectMapper().readTree(json);
        assertNotNull(node.get("className"));
        assertEquals("custom \"quoted\" value", node.get("className").asText());
    }

    @Test
    public void testUtilsJsonStringifyGuardsAgainstReentrantToString() throws Exception {
        AccountPendingInfo malformed = new AccountPendingInfo();
        malformed.setPendingCount("not-a-hex-quantity");

        String json = malformed.toString();
        JsonNode node = Utils.getObjectMapper().readTree(json);
        assertNotNull(node.get("className"));
        assertEquals(AccountPendingInfo.class.getName(), node.get("className").asText());
    }
}
