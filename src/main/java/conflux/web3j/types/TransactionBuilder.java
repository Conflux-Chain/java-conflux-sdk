package conflux.web3j.types;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import conflux.web3j.request.Epoch;
import conflux.web3j.response.Block;
import org.web3j.utils.Strings;

import conflux.web3j.Cfx;
import conflux.web3j.request.Call;
import conflux.web3j.response.UsedGasAndCollateral;

public class TransactionBuilder {
	
	public static final BigDecimal DEFAULT_GAS_OVERFLOW_RATIO = BigDecimal.valueOf(1.3);
	public static final BigDecimal DEFAULT_COLLATERAL_OVERFLOW_RATIO = BigDecimal.valueOf(1.3);
	
	private Address from;
	private BigDecimal gasOverflowRatio;
	private BigDecimal collateralOverflowRatio;
	private RawTransaction tx = new RawTransaction();
	
	public TransactionBuilder(Address from) {
		this(from, DEFAULT_GAS_OVERFLOW_RATIO, DEFAULT_COLLATERAL_OVERFLOW_RATIO);
	}
	
	public TransactionBuilder(Address from, BigDecimal gasOverflowRatio, BigDecimal collateralOverflowRatio) {
		this.from = from;
		this.gasOverflowRatio = gasOverflowRatio;
		this.collateralOverflowRatio = collateralOverflowRatio;
	}
	
	public TransactionBuilder withFrom(Address from) {
		this.from = from;
		return this;
	}
	
	public TransactionBuilder withNonce(BigInteger nonce) {
		this.tx.setNonce(nonce);
		return this;
	}

	public TransactionBuilder withType(BigInteger val) {
		this.tx.setType(val);
		return this;
	}

	public TransactionBuilder withAccessList(List<AccessListEntry> val) {
		this.tx.setAccessList(val);
		return this;
	}

	public TransactionBuilder withMaxPriorityFeePerGas(BigInteger val) {
		this.tx.setType(RawTransaction.TYPE_1559);
		this.tx.setMaxPriorityFeePerGas(val);
		return this;
	}

	public TransactionBuilder withMaxFeePerGas(BigInteger val) {
		this.tx.setType(RawTransaction.TYPE_1559);
		this.tx.setMaxFeePerGas(val);
		return this;
	}
	
	public TransactionBuilder withGasPrice(BigInteger price) {
		this.tx.setGasPrice(price);
		return this;
	}
	
	public TransactionBuilder withGasLimit(BigInteger gasLimit) {
		this.tx.setGas(gasLimit);
		return this;
	}
	
	public TransactionBuilder withGasLimit(long gasLimit) {
		this.tx.setGas(BigInteger.valueOf(gasLimit));
		return this;
	}
	
	public TransactionBuilder withTo(Address to) {
		this.tx.setTo(to);
		return this;
	}
	
	public TransactionBuilder withValue(BigInteger value) {
		this.tx.setValue(value);
		return this;
	}
	
	public TransactionBuilder withStorageLimit(BigInteger storageLimit) {
		this.tx.setStorageLimit(storageLimit);
		return this;
	}
	
	public TransactionBuilder withStorageLimit(long storageLimit) {
		this.tx.setStorageLimit(BigInteger.valueOf(storageLimit));
		return this;
	}
	
	public TransactionBuilder withEpochHeight(BigInteger epoch) {
		this.tx.setEpochHeight(epoch);
		return this;
	}
	
	public TransactionBuilder withEpochHeight(long epoch) {
		this.tx.setEpochHeight(BigInteger.valueOf(epoch));
		return this;
	}
	
	public TransactionBuilder withChainId(BigInteger chainId) {
		this.tx.setChainId(chainId);
		return this;
	}
	
	public TransactionBuilder withChainId(long chainId) {
		this.tx.setChainId(BigInteger.valueOf(chainId));
		return this;
	}
	
	public TransactionBuilder withData(String data) {
		this.tx.setData(data);
		return this;
	}
	
	public RawTransaction build(Cfx cfx) {
		RawTransaction result = copyTransaction(this.tx);
		validateFeeAndType(result);

		this.estimateLimit(cfx, result);
		
		if (result.getNonce() == null) {
			result.setNonce(cfx.getNonce(this.from).sendAndGet());
		}

		if (Objects.equals(result.getType(), RawTransaction.TYPE_1559)) {
			BigInteger explicitMaxFee = result.getMaxFeePerGas();
			if (result.getMaxPriorityFeePerGas() == null) {
				BigInteger maxPriorityFeePerGas = cfx.getMaxPriorityFeePerGas().sendAndGet();
				if (explicitMaxFee != null && maxPriorityFeePerGas.compareTo(explicitMaxFee) > 0) {
					maxPriorityFeePerGas = explicitMaxFee;
				}
				result.setMaxPriorityFeePerGas(maxPriorityFeePerGas);
			}
			if (result.getMaxFeePerGas() == null) {
				Block b = cfx.getBlockByEpoch(Epoch.latestState()).sendAndGet().get();

				BigInteger maxFeePerGas = b.getBaseFeePerGas().multiply(new BigInteger("2")).add(result.getMaxPriorityFeePerGas());
				result.setMaxFeePerGas(maxFeePerGas);
			}
		} else {
			if (result.getGasPrice() == null) {
				BigInteger gasPrice = cfx.getGasPrice().sendAndGet();
				result.setGasPrice(gasPrice);
			}
		}

		if (result.getValue() == null) {
			result.setValue(BigInteger.ZERO);
		}
		
		if (result.getEpochHeight() == null) {
			result.setEpochHeight(cfx.getEpochNumber().sendAndGet());
		}
		
		if (result.getChainId() == null) {
			result.setChainId(cfx.getChainId());
		}
		
		return result;
	}

	private static RawTransaction copyTransaction(RawTransaction source) {
		RawTransaction copy = new RawTransaction();
		copy.setType(source.getType());
		copy.setNonce(source.getNonce());
		copy.setGasPrice(source.getGasPrice());
		copy.setMaxPriorityFeePerGas(source.getMaxPriorityFeePerGas());
		copy.setMaxFeePerGas(source.getMaxFeePerGas());
		copy.setGas(source.getGas());
		copy.setTo(source.getTo());
		copy.setValue(source.getValue());
		copy.setStorageLimit(source.getStorageLimit());
		copy.setEpochHeight(source.getEpochHeight());
		copy.setChainId(source.getChainId());
		copy.setData(source.getData());
		if (source.getAccessList() != null) {
			copy.setAccessList(new ArrayList<>(source.getAccessList()));
		}
		return copy;
	}

	private static void validateFeeAndType(RawTransaction tx) {
		BigInteger type = tx.getType();
		if (type != null
				&& !Objects.equals(type, RawTransaction.TYPE_LEGACY)
				&& !Objects.equals(type, RawTransaction.TYPE_2930)
				&& !Objects.equals(type, RawTransaction.TYPE_1559)) {
			throw new IllegalArgumentException("Unsupported transaction type: " + type);
		}

		boolean hasEip1559Fee = tx.getMaxFeePerGas() != null || tx.getMaxPriorityFeePerGas() != null;
		if (tx.getGasPrice() != null && hasEip1559Fee) {
			throw new IllegalArgumentException("gasPrice cannot be set together with maxFeePerGas or maxPriorityFeePerGas");
		}
		if (tx.getMaxPriorityFeePerGas() != null && tx.getMaxFeePerGas() != null
				&& tx.getMaxPriorityFeePerGas().compareTo(tx.getMaxFeePerGas()) > 0) {
			throw new IllegalArgumentException("maxPriorityFeePerGas cannot exceed maxFeePerGas");
		}
	}
	
	private void estimateLimit(Cfx cfx, RawTransaction target) {
		if (target.getGas() != null && target.getStorageLimit() != null) {
			return;
		}
		
		Call call = new Call();
		call.setFrom(this.from);
		
		Address to = target.getTo();
		if (to != null) {
			call.setTo(to);
		}
		
		BigInteger value = target.getValue();
		if (value != null) {
			call.setValue(value);
		}
		
		String data = target.getData();
		if (!Strings.isEmpty(data)) {
			call.setData(data);
		}
		
		UsedGasAndCollateral estimation = cfx.estimateGasAndCollateral(call).sendAndGet();
		
		if (target.getGas() == null) {
			target.setGas(estimation.getGasLimit());
		}
		
		if (target.getStorageLimit() == null) {
			BigDecimal storageLimit = new BigDecimal(estimation.getStorageCollateralized()).multiply(this.collateralOverflowRatio);
			target.setStorageLimit(storageLimit.toBigInteger());
		}
	}

}
