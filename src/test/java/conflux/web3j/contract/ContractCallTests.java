package conflux.web3j.contract;

import conflux.web3j.Account;
import conflux.web3j.Cfx;
import conflux.web3j.Request;
import conflux.web3j.request.Call;
import conflux.web3j.response.StringResponse;
import conflux.web3j.types.Address;
import conflux.web3j.types.CfxAddress;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class ContractCallTests {

    @Test
    public void deferredRequestsUseIndependentCallObjects() {
        List<Call> capturedCalls = new ArrayList<>();
        Cfx stubCfx = (Cfx) Proxy.newProxyInstance(
                Cfx.class.getClassLoader(),
                new Class<?>[]{Cfx.class},
                (proxy, method, args) -> {
                    if ("call".equals(method.getName())) {
                        Call callArg = (Call) args[0];
                        capturedCalls.add(callArg);
                        return new Request<>(null, "cfx_call", StringResponse.class, callArg);
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
        );

        Address contractAddr = new Address("0x824df34537b198d9955c01c4e5a2a68733707b4f", 1029);
        ContractCall contractCall = new ContractCall(stubCfx, contractAddr);

        org.web3j.abi.datatypes.Address acct1 = new org.web3j.abi.datatypes.Address("0x1000000000000000000000000000000000000001");
        org.web3j.abi.datatypes.Address acct2 = new org.web3j.abi.datatypes.Address("0x1000000000000000000000000000000000000002");

        Request<String, StringResponse> req1 = contractCall.call("balanceOf", acct1);
        String req1DataBefore = ((Call) req1.getParams().get(0)).getData();

        Request<String, StringResponse> req2 = contractCall.call("balanceOf", acct2);
        contractCall.buildValue(BigInteger.valueOf(12345));

        Call call1 = (Call) req1.getParams().get(0);
        Call call2 = (Call) req2.getParams().get(0);

        assertNotSame(call1, call2);
        assertEquals(req1DataBefore, call1.getData());
        assertNotEquals(call1.getData(), call2.getData());
        assertNull(call1.getValue());
        assertEquals(2, capturedCalls.size());
    }

    @Test
    public void tokenWrappersRejectCrossNetworkCfxAddressArguments() {
        Cfx stubCfx = (Cfx) Proxy.newProxyInstance(
                Cfx.class.getClassLoader(),
                new Class<?>[]{Cfx.class},
                (proxy, method, args) -> {
                    if ("getIntNetworkId".equals(method.getName())) {
                        return 1029;
                    }
                    throw new UnsupportedOperationException(method.getName());
                }
        );

        CfxAddress mainnetContract = new CfxAddress("0x824df34537b198d9955c01c4e5a2a68733707b4f", 1029);
        CfxAddress testnetUser = new CfxAddress("0x13d2ba4ed43542e7c54fbb6c5fccb9f269c1f94c", 1);
        CfxAddress mainnetUser = new CfxAddress("0x13d2ba4ed43542e7c54fbb6c5fccb9f269c1f94c", 1029);
        Account account = Account.create(stubCfx, "0x0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");

        ERC20 erc20 = new ERC20(stubCfx, mainnetContract, account);
        assertThrows(IllegalArgumentException.class, () -> erc20.balanceOf(testnetUser));
        assertThrows(IllegalArgumentException.class, () -> erc20.transfer(new Account.Option(), testnetUser, BigInteger.ONE));
        assertThrows(IllegalArgumentException.class, () -> erc20.approve(new Account.Option(), testnetUser, BigInteger.ONE));
        assertThrows(IllegalArgumentException.class, () -> erc20.transferFrom(new Account.Option(), mainnetUser, testnetUser, BigInteger.ONE));

        ERC721 erc721 = new ERC721(stubCfx, mainnetContract, account);
        assertThrows(IllegalArgumentException.class, () -> erc721.approve(new Account.Option(), testnetUser, BigInteger.ONE));
        assertThrows(IllegalArgumentException.class, () -> erc721.transferFrom(new Account.Option(), mainnetUser, testnetUser, BigInteger.ONE));

        ERC1155 erc1155 = new ERC1155(stubCfx, mainnetContract, account);
        assertThrows(IllegalArgumentException.class, () -> erc1155.safeTransferFrom(new Account.Option(), mainnetUser, testnetUser, BigInteger.ONE, BigInteger.ONE, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> erc1155.safeBatchTransferFrom(new Account.Option(), mainnetUser, testnetUser, Collections.singletonList(BigInteger.ONE), Collections.singletonList(BigInteger.ONE), new byte[0]));

        ERC777 erc777 = new ERC777(stubCfx, mainnetContract, account);
        assertThrows(IllegalArgumentException.class, () -> erc777.send(new Account.Option(), testnetUser, BigInteger.ONE, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> erc777.authorizeOperator(new Account.Option(), testnetUser));
    }
}
