package conflux.web3j.contract;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;

import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.Type;

import conflux.web3j.Cfx;
import conflux.web3j.Request;
import conflux.web3j.types.Address;
import conflux.web3j.contract.abi.DecodeUtil;
import conflux.web3j.request.Call;
import conflux.web3j.request.Epoch;
import conflux.web3j.response.StringResponse;
import conflux.web3j.response.UsedGasAndCollateral;

public class ContractCall {
	
	private final Cfx cfx;
	private final Address contractAddress;
	private Address from;
	private BigInteger nonce;
	private BigInteger gasPrice;
	private BigInteger gas;
	private BigInteger value;
	private Epoch epoch;
	
	public ContractCall(Cfx cfx, Address contractAddress) {
		this.cfx = cfx;
		this.contractAddress = contractAddress;
	}

	protected Address getContractAddress() {
		return this.contractAddress;
	}
	
	public ContractCall buildFrom(Address from) {
		this.from = from;
		this.nonce = this.epoch == null
				? this.cfx.getNonce(from).sendAndGet()
				: this.cfx.getNonce(from, this.epoch).sendAndGet();
		return this;
	}
	
	public ContractCall buildGasPrice(BigInteger price) {
		this.gasPrice = price;
		return this;
	}
	
	public ContractCall buildGasLimit(BigInteger gas) {
		this.gas = gas;
		return this;
	}
	
	public ContractCall buildValue(BigInteger value) {
		this.value = value;
		return this;
	}
	
	public ContractCall buildEpoch(Epoch epoch) {
		this.epoch = epoch;
		return this;
	}
	
	public Request<UsedGasAndCollateral, UsedGasAndCollateral.Response> estimateGasAndCollateral(String method, Type<?>... args) {
		Call call = this.createCall(method, args);
		Epoch targetEpoch = this.epoch;
		
		return targetEpoch == null
				? this.cfx.estimateGasAndCollateral(call)
				: this.cfx.estimateGasAndCollateral(call, targetEpoch);
	}
	
	private Call createCall(String method, Type<?>... args) {
		Call call = new Call();
		call.setTo(this.contractAddress);
		call.setFrom(this.from);
		call.setNonce(this.nonce);
		call.setGasPrice(this.gasPrice);
		call.setGas(this.gas);
		call.setValue(this.value);

		if (method == null || method.isEmpty()) {
			call.setData(null);
		} else {
			Function function = new Function(method, Arrays.asList(args), Collections.emptyList());
			String data = FunctionEncoder.encode(function);
			call.setData(data);
		}
		return call;
	}
	
	public Request<String, StringResponse> call(String method, Type<?>... args) {
		Call call = this.createCall(method, args);
		Epoch targetEpoch = this.epoch;
		
		return targetEpoch == null
				? this.cfx.call(call)
				: this.cfx.call(call, targetEpoch);
	}

	public <D, T extends Type<D>> D callAndGet(Class<T> returnType, String method, Type<?>... args) {
		String rawData = this.call(method, args).sendAndGet();
		return DecodeUtil.decode(rawData, returnType);
	}

}
