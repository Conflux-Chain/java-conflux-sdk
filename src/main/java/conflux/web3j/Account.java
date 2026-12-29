package conflux.web3j;

import java.io.File;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.security.SecureRandom;

import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.Type;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.ECKeyPair;
import org.web3j.crypto.Keys;
import org.web3j.crypto.MnemonicUtils;
import org.web3j.utils.Numeric;
import org.web3j.utils.Strings;


import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.ObjectMapper;

import conflux.web3j.request.Call;
import conflux.web3j.response.UsedGasAndCollateral;
import conflux.web3j.types.Address;
import conflux.web3j.types.AddressException;
import conflux.web3j.types.AddressType;
import conflux.web3j.types.RawTransaction;
import conflux.web3j.types.SendTransactionResult;
import conflux.web3j.types.TransactionBuilder;

import static org.web3j.crypto.Hash.hmacSha512;


public class Account {
	
	private Cfx cfx;
	private Address address;

	private AccountManager am;
	private ECKeyPair ecKeyPair;
	
	private Account(Cfx cfx, Address address) {
		this.cfx = cfx;
		this.address = address;
	}

	public Account(Cfx cfx, Address address, ECKeyPair ecKeyPair) {
		if (address == null) {
			throw new IllegalArgumentException("Address must not be null");
		}
		if (ecKeyPair == null) {
			throw new IllegalArgumentException("ECKeyPair must not be null");
		}
		if (cfx != null && address.getNetworkId() != cfx.getIntNetworkId()) {
			throw new IllegalArgumentException(
					String.format("Address networkId (%d) does not match Cfx networkId (%d)",
							address.getNetworkId(), cfx.getIntNetworkId()));
		}
		AccountManager.validatePrivateKeyScalar(ecKeyPair.getPrivateKey());
		ECKeyPair rebuilt = ECKeyPair.create(ecKeyPair.getPrivateKey());
		if (ecKeyPair.getPublicKey() != null && !ecKeyPair.getPublicKey().equals(rebuilt.getPublicKey())) {
			throw new IllegalArgumentException("ECKeyPair public key does not match private key");
		}
		String derivedHex = AddressType.User.normalize(Keys.getAddress(rebuilt));
		if (!derivedHex.equalsIgnoreCase(address.getHexAddress())) {
			throw new IllegalArgumentException(
					String.format("Address (%s) does not match ECKeyPair address (%s)",
							address.getHexAddress(), derivedHex));
		}
		this.cfx = cfx;
		this.address = address;
		this.ecKeyPair = rebuilt;
	}
	
	public static Account unlock(Cfx cfx, AccountManager am, Address address, String password) throws Exception {
		return unlock(cfx, am, address, password, Duration.ZERO);
	}
	
	public static Account unlock(Cfx cfx, AccountManager am, Address address, String password, Duration unlockTimeout) throws Exception {
		if (am == null) {
			throw new IllegalArgumentException("AccountManager must not be null");
		}
		if (address == null) {
			throw new IllegalArgumentException("Address must not be null");
		}
		if (address.getNetworkId() != am.getNetworkId()) {
			throw new IllegalArgumentException(
					String.format("Address networkId (%d) does not match AccountManager networkId (%d)",
							address.getNetworkId(), am.getNetworkId()));
		}
		if (cfx != null) {
			int cfxNetId = cfx.getIntNetworkId();
			if (am.getNetworkId() != cfxNetId) {
				throw new IllegalArgumentException(
						String.format("AccountManager networkId (%d) does not match Cfx networkId (%d)",
								am.getNetworkId(), cfxNetId));
			}
		}
		if (!am.unlock(address, password, unlockTimeout)) {
			throw new Exception("account not found in keystore");
		}
		
		Account account = new Account(cfx, address);
		account.am = am;
		return account;
	}
	
	public static Account create(Cfx cfx, String privateKey) throws AddressException {
		ECKeyPair keyPair = AccountManager.parseAndValidatePrivateKey(privateKey);
		Credentials credentials = Credentials.create(keyPair);
		String hexAddress = AddressType.User.normalize(credentials.getAddress());
		Address address = new Address(hexAddress, cfx.getIntNetworkId());
		Account account = new Account(cfx, address);
		account.ecKeyPair = credentials.getEcKeyPair();
		return account;
	}

	public static Account random(Cfx cfx) throws Exception{
		Credentials credentials = Credentials.create(org.web3j.crypto.Keys.createEcKeyPair());
		String hexAddress = AddressType.User.normalize(credentials.getAddress());
		Address address = new Address(hexAddress, cfx.getIntNetworkId());
		Account account = new Account(cfx, address);
		account.ecKeyPair = credentials.getEcKeyPair();
		return account;
	}
	
	@JsonIgnore
	public Cfx getCfx() {
		return cfx;
	}
	
	public Address getAddress() {
		return address;
	}

	public String getHexAddress() {
		return this.address.getHexAddress();
	}

	public String getMappedEVMSpaceAddress() {
		return this.address.getMappedEVMSpaceAddress();
	}

	@JsonIgnore
	public BigInteger getPoolNonce() {
		return cfx.txpoolNextNonce(this.address).sendAndGet();
	}
	
	/**
	 * @throws IllegalArgumentException if the transaction chainId does not match the network
	 *         of this account.
	 */
	public String sign(RawTransaction tx) throws Exception {
		if (this.ecKeyPair == null) {
			return this.am.signTransaction(tx, this.getAddress());
		}
		if (!BigInteger.valueOf(this.address.getNetworkId()).equals(tx.getChainId())) {
			throw new IllegalArgumentException(
					String.format("Sender address networkId (%d) does not match transaction chainId (%s)",
							this.address.getNetworkId(), tx.getChainId()));
		}
		return tx.sign(this.ecKeyPair);
	}
	
	public SendTransactionResult send(String signedTx) throws Exception {
		SendTransactionResult result = this.cfx.sendRawTransactionAndGet(signedTx);
		return result;
	}
	
	public String mustSend(String signedTx) throws Exception {
		SendTransactionResult result = this.send(signedTx);
		
		if (result.getRawError() != null) {
			throw new RpcException(result.getRawError());
		}
		
		return result.getTxHash();
	}
	
	public String mustSend(RawTransaction tx) throws Exception {
		String signedTx = this.sign(tx);
		return this.mustSend(signedTx);
	}
	
	public SendTransactionResult send(RawTransaction tx) throws Exception {
		String signedTx = this.sign(tx);
		return this.send(signedTx);
	}
	
	public String transfer(Address to, BigInteger value) throws Exception {
		return this.transfer(new Option(), to, value);
	}
	
	public String transfer(Option option, Address to, BigInteger value) throws Exception {
		RawTransaction tx = this.buildRawTransaction(option, to, null);
		tx.setValue(value);
		return this.mustSend(tx);
	}

	protected RawTransaction buildRawTransaction(Option option, Address to, String data) {
		return option.buildTx(this.cfx, this.address, this.getPoolNonce(), to, data);
	}

	protected RawTransaction buildRawTransaction(Option option, Address to, String data, BigInteger nonce) {
		return option.buildTx(this.cfx, this.address, nonce, to, data);
	}
	
	public String deploy(String bytecodes, Type<?>... constructorArgs) throws Exception {
		return this.deploy(new Option(), bytecodes, constructorArgs);
	}
	
	public String deploy(Option option, String bytecodes, Type<?>... constructorArgs) throws Exception {
		bytecodes = Numeric.prependHexPrefix(bytecodes);
		if (constructorArgs != null && constructorArgs.length > 0) {
			bytecodes += FunctionEncoder.encodeConstructor(Arrays.asList(constructorArgs));
		}
		
		RawTransaction tx = this.buildRawTransaction(option, null, bytecodes);
		return this.mustSend(tx);
	}
	
	public String deployFile(String file, Type<?>... constructorArgs) throws Exception {
		return this.deployFile(new Option(), file, constructorArgs);
	}
	
	public String deployFile(Option option, String file, Type<?>... constructorArgs) throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		String bytecode = (String) mapper.readValue(new File(file), Map.class).get("bytecode");
		return this.deploy(option, bytecode, constructorArgs);
	}
	
	public String call(Address contract, String method, Type<?>... inputs) throws Exception {
		return this.call(new Option(), contract, method, inputs);
	}
	
	public String call(Option option, Address contract, String method, Type<?>... inputs) throws Exception {
		String data = "";
		
		if (!Strings.isEmpty(method)) {
			Function function = new Function(method, Arrays.asList(inputs), Collections.emptyList());
			data = FunctionEncoder.encode(function);
		}
		
		return this.callWithData(option, contract, data);
	}
	
	public String callWithData(Address contract, String data) throws Exception {
		return this.callWithData(new Option(), contract, data);
	}
	
	public String callWithData(Option option, Address contract, String data) throws Exception {
		RawTransaction tx = this.buildRawTransaction(option, contract, data);
		return this.mustSend(tx);
	}
	
	public static class Option {
		private BigInteger gasPrice;
		private BigInteger gasLimit;
		private BigInteger storageLimit;
		private BigInteger value = BigInteger.ZERO;
		private BigInteger epochHeight;
		private BigInteger chainId;
		
		private BigDecimal gasOverflowRatio;
		private BigDecimal collateralOverflowRatio;
		
		public Option() {
			this(TransactionBuilder.DEFAULT_GAS_OVERFLOW_RATIO, TransactionBuilder.DEFAULT_COLLATERAL_OVERFLOW_RATIO);
		}
		
		public Option(BigDecimal gasOverflowRatio, BigDecimal collateralOverflowRatio) {
			this.gasOverflowRatio = gasOverflowRatio;
			this.collateralOverflowRatio = collateralOverflowRatio;
		}
		
		public Option withGasPrice(BigInteger price) {
			this.gasPrice = price;
			return this;
		}
		
		public Option withGasLimit(BigInteger gasLimit) {
			this.gasLimit = gasLimit;
			return this;
		}
		
		public Option withGasLimit(long gasLimit) {
			this.gasLimit = BigInteger.valueOf(gasLimit);
			return this;
		}
		
		public Option withStorageLimit(BigInteger storageLimit) {
			this.storageLimit = storageLimit;
			return this;
		}
		
		public Option withStorageLimit(long storageLimit) {
			this.storageLimit = BigInteger.valueOf(storageLimit);
			return this;
		}
		
		public Option withValue(BigInteger value) {
			this.value = value;
			return this;
		}
		
		public Option withEpochHeight(BigInteger epoch) {
			this.epochHeight = epoch;
			return this;
		}
		
		public Option withEpochHeight(long epoch) {
			this.epochHeight = BigInteger.valueOf(epoch);
			return this;
		}
		
		public Option withChainId(BigInteger chainId) {
			this.chainId = chainId;
			return this;
		}
		
		public Option withChainId(long chainId) {
			this.chainId = BigInteger.valueOf(chainId);
			return this;
		}
		
		public RawTransaction buildTx(Cfx cfx, Address from, BigInteger nonce, Address to, String data) {
			BigInteger resolvedEpochHeight = this.epochHeight != null
					? this.epochHeight
					: cfx.getEpochNumber().sendAndGet();

			BigInteger resolvedGasLimit = this.gasLimit;
			BigInteger resolvedStorageLimit = this.storageLimit;

			if (resolvedGasLimit == null || resolvedStorageLimit == null) {
				boolean isPlainTransfer = Strings.isEmpty(data) && to != null
						&& (to.getType() == AddressType.Null || to.getType() == AddressType.User);
				if (isPlainTransfer) {
					if (resolvedGasLimit == null) {
						resolvedGasLimit = CfxUnit.DEFAULT_GAS_LIMIT;
					}
					if (resolvedStorageLimit == null) {
						resolvedStorageLimit = BigInteger.ZERO;
					}
				} else {
					Call call = new Call();
					if (from != null) {
						call.setFrom(from);
					}
					if (to != null) {
						call.setTo(to);
					}
					call.setValue(this.value);
					if (!Strings.isEmpty(data)) {
						call.setData(data);
					}

					UsedGasAndCollateral estimation = cfx.estimateGasAndCollateral(call).sendAndGet();

					if (resolvedGasLimit == null) {
						resolvedGasLimit = estimation.getGasLimit();
					}
					if (resolvedStorageLimit == null) {
						resolvedStorageLimit = new BigDecimal(estimation.getStorageCollateralized())
								.multiply(this.collateralOverflowRatio)
								.toBigInteger();
					}
				}
			}

			RawTransaction tx = RawTransaction.create(nonce, resolvedGasLimit, to, this.value, resolvedStorageLimit, resolvedEpochHeight, data);
			
			if (this.gasPrice != null) {
				tx.setGasPrice(this.gasPrice);
			} else if (tx.getGasPrice() == null) {
				BigInteger gasPrice = cfx.getGasPrice().sendAndGet();
				tx.setGasPrice(gasPrice);
			}

			if (this.chainId != null) {
				tx.setChainId(this.chainId);
			} else {
				tx.setChainId(cfx.getChainId());
			}
			
			return tx;
		}
	}

	@JsonIgnore
	public String getPrivateKey() {
		return Numeric.toHexStringNoPrefix(ecKeyPair.getPrivateKey());
	}
}
