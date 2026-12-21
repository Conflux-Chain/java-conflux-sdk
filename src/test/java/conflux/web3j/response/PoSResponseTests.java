package conflux.web3j.response;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class PoSResponseTests {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void testPoSEconomicsFields() throws IOException {
        PoSEconomics economics = mapper.readValue(
                "{\"distributablePosInterest\":\"0x1\",\"lastDistributeBlock\":\"0x2\",\"totalPosStakingTokens\":\"0x3\"}",
                PoSEconomics.class);
        assertEquals(BigInteger.valueOf(1), economics.getDistributablePosInterest());
        assertEquals(BigInteger.valueOf(2), economics.getLastDistributeBlock());
        assertEquals(BigInteger.valueOf(3), economics.getTotalPosStakingTokens());
    }

    @Test
    public void testPoSAccountRewardFields() throws IOException {
        PoSAccountReward reward = mapper.readValue(
                "{\"posAddress\":\"0xaa\",\"powAddress\":\"0xbb\",\"reward\":\"0x4\"}",
                PoSAccountReward.class);
        assertEquals("0xaa", reward.getPosAddress());
        assertEquals("0xbb", reward.getPowAddress());
        assertEquals(BigInteger.valueOf(4), reward.getReward());
    }
}
