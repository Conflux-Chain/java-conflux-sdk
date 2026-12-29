package conflux.web3j;

import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import conflux.web3j.types.Address;
import org.web3j.crypto.CipherException;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.ECKeyPair;
import org.web3j.crypto.Keys;
import org.web3j.crypto.Sign;
import org.web3j.crypto.Wallet;
import org.web3j.crypto.WalletFile;
import org.web3j.crypto.WalletUtils;
import org.web3j.utils.Numeric;

import com.fasterxml.jackson.databind.ObjectMapper;

import conflux.web3j.types.AddressType;
import conflux.web3j.types.RawTransaction;

/**
 * AccountManager manages Conflux accounts at local file system.
 *
 */
public class AccountManager {
	
	private static final ObjectMapper objectMapper = new ObjectMapper();
	private static final String keyfilePrefix = "conflux-keyfile-";
	private static final String keyfileExt = ".json";
	
	// directory to store the key files.
	private String dir;
	private Path dirPath;
	// unlocked accounts: map<address, item>
	private ConcurrentHashMap<String, UnlockedItem> unlocked;

	private int networkId;
	
	/**
	 * Create a AccountManager instance with default directory.
	 * @param networkId networkId
	 * @throws Exception if failed to create directories.
	 */
	public AccountManager(int networkId) throws Exception {
		this(getDefaultDirectory(), networkId);
	}
	
	/**
	 * Create a AccountManager instance with specified directory.
	 * @param dir directory to store key files.
	 * @param networkId networkId
	 * @throws IOException if failed to create directories.
	 */
	public AccountManager(String dir, int networkId) throws IOException {
		Path p = Paths.get(dir).normalize();
		createOwnerOnlyDirectories(p);
		this.dir = p.toString();
		this.dirPath = p;
		this.networkId = networkId;
		this.unlocked = new ConcurrentHashMap<String, UnlockedItem>();
	}
	
	/**
	 * Create missing directories with access for the owner only. An existing directory keeps its permissions.
	 */
	private static void createOwnerOnlyDirectories(Path path) throws IOException {
		try {
			Files.createDirectories(path, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
					java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")));
		} catch (UnsupportedOperationException e) {
			// not a POSIX file system
			Files.createDirectories(path);
		}
	}
	
	/**
	 * Get the directory to store key files.
	 * @return directory path.
	 */
	public String getDirectory() {
		return this.dir;
	}

	/**
	 * Get the network ID configured for this AccountManager.
	 * @return networkId.
	 */
	public int getNetworkId() {
		return this.networkId;
	}
	
	/**
	 * Get the default directory to store key files.
	 * @return directory path.
	 */
	public static String getDefaultDirectory() {
		String osName = System.getProperty("os.name").toLowerCase();
		
		if (osName.startsWith("mac")) {
            return String.format("%s%sLibrary%sConflux", System.getProperty("user.home"), File.separator, File.separator);
        } else if (osName.startsWith("win")) {
            return String.format("%s%sConflux", System.getenv("APPDATA"), File.separator);
        } else {
            return String.format("%s%s.conflux", System.getProperty("user.home"), File.separator);
        }
	}
	
	/**
	 * Create a new account with specified password.
	 * @param password used to encrypt the key file.
	 * @return address of new created account.
	 * @throws Exception if failed to create file
	 */
	public Address create(String password) throws Exception {
		return this.createKeyFile(password, Keys.createEcKeyPair());
	}
	
	protected Address createKeyFile(String password, ECKeyPair ecKeyPair) throws Exception {
		return this.writeKeyFile(password, ecKeyPair, null);
	}

	private Address writeKeyFile(String password, ECKeyPair ecKeyPair, Path targetPath) throws Exception {
		if (password == null) {
			throw new IllegalArgumentException("Password must not be null");
		}
		validatePrivateKeyScalar(ecKeyPair == null ? null : ecKeyPair.getPrivateKey());

		WalletFile walletFile = Wallet.createStandard(password, ecKeyPair);
		walletFile.setAddress(AddressType.User.normalize(walletFile.getAddress()));

		Path keyfilePath = targetPath != null
				? targetPath
				: this.dirPath.resolve(String.format("%s%s%s", keyfilePrefix, walletFile.getAddress(), keyfileExt));
		byte[] content = objectMapper.writeValueAsBytes(walletFile);

		Path tempFile = createTempKeyFile();
		try {
			Files.write(tempFile, content, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
			try {
				Files.move(tempFile, keyfilePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tempFile, keyfilePath, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (Exception e) {
			Files.deleteIfExists(tempFile);
			throw e;
		}

		return new Address(walletFile.getAddress(), this.networkId);
	}

	private List<Path> findKeyFiles(String hexAddress) throws IOException {
		try (Stream<Path> stream = Files.list(this.dirPath)) {
			return stream
					.filter(path -> this.parseAddressFromFilename(path.getFileName().toString()).equalsIgnoreCase(hexAddress))
					.collect(Collectors.toList());
		}
	}

	private Path createTempKeyFile() throws IOException {
		try {
			Set<PosixFilePermission> ownerOnly = PosixFilePermissions.fromString("rw-------");
			return Files.createTempFile(this.dirPath, keyfilePrefix, ".tmp",
					PosixFilePermissions.asFileAttribute(ownerOnly));
		} catch (UnsupportedOperationException e) {
			Path tempFile = Files.createTempFile(this.dirPath, keyfilePrefix, ".tmp");
			File file = tempFile.toFile();
			file.setReadable(false, false);
			file.setWritable(false, false);
			file.setExecutable(false, false);
			file.setReadable(true, true);
			file.setWritable(true, true);
			return tempFile;
		}
	}

	static ECKeyPair parseAndValidatePrivateKey(String privateKey) {
		if (privateKey == null) {
			throw new IllegalArgumentException("Private key must not be null");
		}
		String trimmed = privateKey.trim();
		if (trimmed.isEmpty() || trimmed.startsWith("-") || trimmed.startsWith("+")) {
			throw new IllegalArgumentException("Invalid private key format");
		}
		String clean = Numeric.cleanHexPrefix(trimmed);
		if (clean.isEmpty() || !clean.matches("[0-9a-fA-F]+")) {
			throw new IllegalArgumentException("Invalid private key hex format");
		}
		BigInteger key = new BigInteger(clean, 16);
		validatePrivateKeyScalar(key);
		return ECKeyPair.create(key);
	}

	static void validatePrivateKeyScalar(BigInteger privateKey) {
		BigInteger curveN = Sign.CURVE_PARAMS.getN();
		if (privateKey == null || privateKey.compareTo(BigInteger.ONE) < 0 || privateKey.compareTo(curveN) >= 0) {
			throw new IllegalArgumentException("Private key scalar must be in the interval [1, n - 1]");
		}
	}

	private static String unlockedKey(Address address) {
		return address.getHexAddress().toLowerCase();
	}
	
	/**
	 * List all managed accounts.
	 * @return list of addresses of all managed accounts.
	 * @throws IOException if read files failed
	 */
	public List<Address> list() throws IOException {
		return Files.list(this.dirPath)
				.map(path -> this.parseAddressFromFilename(path.getFileName().toString()))
				.filter(path -> !path.isEmpty())
				.sorted()
				.map(hexAddress -> new Address(hexAddress, this.networkId))
				.collect(Collectors.toList());
	}
	
	/**
	 * Parse the address from the specified key file name.
	 * @param filename key file name.
	 * @return account address of the key file.
	 */
	protected String parseAddressFromFilename(String filename) {
		if (!filename.startsWith(keyfilePrefix) || !filename.endsWith(keyfileExt)) {
			return "";
		}
		
		String hexAddress = filename.substring(keyfilePrefix.length(), filename.length() - keyfileExt.length());
		
		try {
			AddressType.validateHexAddress(hexAddress, AddressType.User);
		} catch (Exception e) {
			return "";
		}
		
		return hexAddress;
	}
	
	private Optional<Address> imports(Credentials credentials, String password) throws Exception {
		if (credentials == null || credentials.getEcKeyPair() == null) {
			throw new IllegalArgumentException("Credentials must not be null");
		}
		validatePrivateKeyScalar(credentials.getEcKeyPair().getPrivateKey());
		String hexAddress = AddressType.User.normalize(credentials.getAddress());
		Address address = new Address(hexAddress, this.networkId);
		if (this.exists(address)) {
			return Optional.empty();
		}
		
		this.createKeyFile(password, credentials.getEcKeyPair());
		
		return Optional.of(address);
	}
	
	/**
	 * Import unmanaged account from external key file.
	 * @param keyFile key file path.
	 * @param password decrypt the external key file.
	 * @param newPassword encrypt the new created/managed key file.
	 * @return imported account address if not exists. Otherwise, return <code>Optional.empty()</code>.
	 * @throws Exception if load keyFile failed
	 */
	public Optional<Address> imports(String keyFile, String password, String newPassword) throws Exception {
		Credentials importedCredentials = WalletUtils.loadCredentials(password, keyFile);
		return this.imports(importedCredentials, newPassword);
	}
	
	/**
	 * Import unmanaged account from a private key.
	 * @param privateKey private key to import.
	 * @param password encrypt the new created/managed key file.
	 * @return imported account address if not exists. Otherwise, return <code>Optional.empty()</code>.
	 * @throws Exception if create file failed
	 */
	public Optional<Address> imports(String privateKey, String password) throws Exception {
		ECKeyPair keyPair = parseAndValidatePrivateKey(privateKey);
		return this.imports(Credentials.create(keyPair), password);
	}
	
	/**
	 * Check whether the specified account address is managed.
	 * @param address account address.
	 * @return <code>true</code> if the specified account address is managed. Otherwise, <code>false</code>.
	 * @throws Exception if read file failed
	 */
	public boolean exists(Address address) throws Exception {
		return Files.list(this.dirPath)
				.map(path -> this.parseAddressFromFilename(path.getFileName().toString()))
				.anyMatch(path -> path.equalsIgnoreCase(address.getHexAddress()));
	}
	
	/**
	 * Delete the key file of specified account from key store after verifying the password.
	 * It will also clear the record if the specified account is unlocked.
	 * @param address account address to delete.
	 * @param password password to verify ownership of the key file.
	 * @return <code>false</code> if the specified account not found. Otherwise, <code>true</code>.
	 * @throws Exception if password verification or file delete failed
	 */
	public boolean delete(Address address, String password) throws Exception {
		if (password == null) {
			throw new IllegalArgumentException("Password must not be null");
		}
		String hexAddress = address.getHexAddress();
		List<Path> files = this.findKeyFiles(hexAddress);
		
		if (files.isEmpty()) {
			return false;
		}

		for (Path file : files) {
			WalletUtils.loadCredentials(password, file.toString());
		}
		
		for (Path file : files) {
			Files.delete(file.normalize());
		}
		
		this.unlocked.remove(unlockedKey(address));
		
		return true;
	}

	/**
	 * Delete the key file of specified account from key store.
	 * It will also clear the record if the specified account is unlocked.
	 * @param address account address to delete.
	 * @return <code>false</code> if the specified account not found. Otherwise, <code>true</code>.
	 * @throws Exception if file delete failed
	 * @deprecated Use {@link #delete(Address, String)} to require password verification before deleting a keyfile.
	 */
	@Deprecated
	public boolean delete(Address address) throws Exception {
		String hexAddress = address.getHexAddress();
		List<Path> files = this.findKeyFiles(hexAddress);
		
		if (files.isEmpty()) {
			return false;
		}
		
		for (Path file : files) {
			Files.delete(file.normalize());
		}
		
		this.unlocked.remove(unlockedKey(address));
		
		return true;
	}
	
	/**
	 * Update the password of key file for the specified account address.
	 * @param address account address to update key file.
	 * @param password password to decrypt the original key file.
	 * @param newPassword password to encrypt the new key file.
	 * @return <code>false</code> if the specified account not found. Otherwise, <code>true</code>.
	 * @throws Exception if file read failed
	 */
	public boolean update(Address address, String password, String newPassword) throws Exception {
		if (password == null) {
			throw new IllegalArgumentException("Password must not be null");
		}
		if (newPassword == null) {
			throw new IllegalArgumentException("New password must not be null");
		}
		List<Path> files = this.findKeyFiles(address.getHexAddress());
		
		if (files.isEmpty()) {
			return false;
		}
		
		Path existingFile = files.get(0).normalize();
		ECKeyPair ecKeyPair = WalletUtils.loadCredentials(password, existingFile.toString()).getEcKeyPair();
		this.writeKeyFile(newPassword, ecKeyPair, existingFile);
		this.unlocked.remove(unlockedKey(address));
		
		return true;
	}
	
	/**
	 * Export private key for the specified account address.
	 * @param address account address to export private key.
	 * @param password to decrypt the original key file.
	 * @return private key if account exists. Otherwise, <code>null</code>.
	 * @throws Exception if file read failed
	 */
	public String exportPrivateKey(Address address, String password) throws Exception {
		List<Path> files = Files.list(this.dirPath)
				.filter(path -> this.parseAddressFromFilename(path.getFileName().toString()).equalsIgnoreCase(address.getHexAddress()))
				.collect(Collectors.toList());
		
		if (files.isEmpty()) {
			return null;
		}
		
		ECKeyPair ecKeyPair = WalletUtils.loadCredentials(password, files.get(0).toString()).getEcKeyPair();
		return "0x" + ecKeyPair.getPrivateKey().toString(16);
	}
	
	/**
	 * Unlock the specified account for a period to allow signing multiple transactions at a time.
	 * @param address account address to unlock.
	 * @param password decrypt the key file.
	 * @param timeout a period of time to unlock the account. Empty timeout indicates unlock the account indefinitely.
	 * @return <code>false</code> if the specified account not found. Otherwise, <code>true</code>.
	 * @throws Exception if file read failed
	 */
	public boolean unlock(Address address, String password, Duration... timeout) throws Exception {
		String hexAddress = address.getHexAddress();
		List<Path> files = this.findKeyFiles(hexAddress);
		
		if (files.isEmpty()) {
			return false;
		}
		
		Credentials credentials = WalletUtils.loadCredentials(password, files.get(0).toString());
		
		UnlockedItem item;
		
		if (timeout != null && timeout.length > 0 && timeout[0] != null && timeout[0].compareTo(Duration.ZERO) > 0) {
			item = new UnlockedItem(credentials.getEcKeyPair(), Optional.of(timeout[0]), password);
		} else {
			item = new UnlockedItem(credentials.getEcKeyPair(), Optional.empty(), password);
		}
		
		this.unlocked.put(unlockedKey(address), item);
		
		return true;
	}
	
	/**
	 * Lock the specified account.
	 * @param address account address to lock.
	 * @return <code>true</code> if the specified account has already been unlocked and not expired. Otherwise, <code>false</code>.
	 */
	public boolean lock(Address address) {
		UnlockedItem item = this.unlocked.remove(unlockedKey(address));
		return item != null && !item.expired();
	}
	
	/**
	 * Sign a raw transaction with specified account.
	 * @param tx transaction to sign with.
	 * @param address account address to sign the transaction.
	 * @param password decrypt the key file. If empty, the account should be unlocked already.
	 * @return signed and RLP encoded transaction.
	 * @exception IllegalArgumentException if account not found, or password not specified for locked account, or password expired for unlocked account.
	 * @throws Exception if get keypair failed
	 */
	public String signTransaction(RawTransaction tx, Address address, String... password) throws Exception {
		if (tx == null) {
			throw new IllegalArgumentException("Transaction must not be null");
		}
		if (tx.getChainId() == null) {
			throw new IllegalArgumentException("Transaction chainId must not be null");
		}
		if (!BigInteger.valueOf(this.networkId).equals(tx.getChainId())) {
			throw new IllegalArgumentException(
					String.format("AccountManager networkId (%d) does not match transaction chainId (%s)",
							this.networkId, tx.getChainId()));
		}
		if (address != null && !BigInteger.valueOf(address.getNetworkId()).equals(tx.getChainId())) {
			throw new IllegalArgumentException(
					String.format("Sender address networkId (%d) does not match transaction chainId (%s)",
							address.getNetworkId(), tx.getChainId()));
		}
		ECKeyPair ecKeyPair = this.getEcKeyPair(address, password);
		return tx.sign(ecKeyPair);
	}
	
	private ECKeyPair getEcKeyPair(Address cfxAddress, String... password) throws IOException, CipherException {
		String address = unlockedKey(cfxAddress);
		UnlockedItem item = this.unlocked.get(address);
		
		if (password == null || password.length == 0 || password[0] == null || password[0].isEmpty()) {	
			if (item == null) {
				throw new IllegalArgumentException("password not specified for locked account");
			}
			
			if (item.expired()) {
				this.unlocked.remove(address);
				throw new IllegalArgumentException("password expired for unlocked account");
			}
			
			return item.getEcKeyPair();
		} else {
			if (item != null) {
				if (item.expired()) {
					this.unlocked.remove(address);
				} else if (item.matchesPassword(password[0])) {
					return item.getEcKeyPair();
				} else {
					throw new CipherException("Invalid password provided");
				}
			}
			
			List<Path> files = this.findKeyFiles(address);
			
			if (files.isEmpty()) {
				throw new IllegalArgumentException("account not found");
			}
			
			return WalletUtils.loadCredentials(password[0], files.get(0).toString()).getEcKeyPair();
		}
	}
	
	/**
	 * Sign a message with the specified account.
	 * When {@code needToHash} is {@code true}, the Conflux personal-sign prefix
	 * ({@code "\u0019Conflux Signed Message:\n" + message.length}) is applied before hashing.
	 * When {@code needToHash} is {@code false}, {@code message} is signed directly as a raw 32-byte hash without domain prefix.
	 */
	public String signMessage(byte[] message, boolean needToHash, Address address, String... password) throws Exception {
		ECKeyPair ecKeyPair = this.getEcKeyPair(address, password);
		return signMessage(message, needToHash, ecKeyPair);
	}
	
	public static String signMessage(byte[] message, boolean needToHash, ECKeyPair ecKeyPair) {
		Sign.SignatureData data = needToHash
				? conflux.web3j.crypto.Sign.signPrefixedMessage(message, ecKeyPair)
				: Sign.signMessage(message, ecKeyPair, false);
		
		byte[] rsv = new byte[data.getR().length + data.getS().length + data.getV().length];
		System.arraycopy(data.getR(), 0, rsv, 0, data.getR().length);
		System.arraycopy(data.getS(), 0, rsv, data.getR().length, data.getS().length);
		System.arraycopy(data.getV(), 0, rsv, data.getR().length + data.getS().length, data.getV().length);
		
		return Numeric.toHexString(rsv);
	}
}

class UnlockedItem {
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();
	private ECKeyPair ecKeyPair;
	private Optional<Instant> until;
	private final byte[] passwordSalt;
	private final byte[] passwordHash;
	
	public UnlockedItem(ECKeyPair ecKeyPair, Optional<Duration> timeout, String password) {
		this.ecKeyPair = ecKeyPair;
		this.passwordSalt = new byte[16];
		SECURE_RANDOM.nextBytes(this.passwordSalt);
		this.passwordHash = hashPassword(this.passwordSalt, password);
		
		if (!timeout.isPresent()) {
			this.until = Optional.empty();
		} else {
			this.until = Optional.of(Instant.now().plusNanos(timeout.get().toNanos()));
		}
	}

	private static byte[] hashPassword(byte[] salt, String password) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			digest.update(salt);
			digest.update((password == null ? "" : password).getBytes(StandardCharsets.UTF_8));
			return digest.digest();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 not available", e);
		}
	}
	
	public ECKeyPair getEcKeyPair() {
		return ecKeyPair;
	}

	public boolean matchesPassword(String candidate) {
		return MessageDigest.isEqual(this.passwordHash, hashPassword(this.passwordSalt, candidate));
	}
	
	public boolean expired() {
		return this.until.isPresent() && this.until.get().isBefore(Instant.now());
	}
}
