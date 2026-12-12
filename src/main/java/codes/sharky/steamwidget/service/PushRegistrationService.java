package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.DeviceToken;
import codes.sharky.steamwidget.model.PushPrefs;
import codes.sharky.steamwidget.model.PushType;
import codes.sharky.steamwidget.repository.DeviceTokenRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Stores the devices of signed-in app users and their per-account notification opt-ins. */
@Service
public class PushRegistrationService {

    private final DeviceTokenRepository repository;

    public PushRegistrationService(DeviceTokenRepository repository) {
        this.repository = repository;
    }

    /**
     * Registers (or re-registers) a device. A token that was registered to another account moves to
     * the caller; a new device inherits the account's current opt-ins, or all-off for a first device.
     */
    public void register(String steamId, String token, String platform) {
        Optional<DeviceToken> existing = repository.findById(token);
        DeviceToken device = existing.orElseGet(() -> new DeviceToken(token, steamId, platform));
        boolean needsPrefs = existing.isEmpty() || !steamId.equals(device.getSteam64id());
        if (needsPrefs) {
            device.applyPrefs(prefsFor(steamId));
        }
        device.setSteam64id(steamId);
        device.setPlatform(platform);
        device.setUpdatedAt(Instant.now());
        repository.save(device);
    }

    /** Applies the opt-ins to every device of the account. */
    public void updatePrefs(String steamId, PushPrefs prefs) {
        for (DeviceToken device : repository.findBySteam64id(steamId)) {
            device.applyPrefs(prefs);
            device.setUpdatedAt(Instant.now());
            repository.save(device);
        }
    }

    public PushPrefs prefsFor(String steamId) {
        return repository.findBySteam64id(steamId).stream().findFirst()
                .map(DeviceToken::prefs).orElse(PushPrefs.ALL_OFF);
    }

    public List<String> tokensFor(String steamId, PushType type) {
        return repository.findBySteam64id(steamId).stream()
                .filter(d -> d.wants(type)).map(DeviceToken::getToken).toList();
    }

    /** Accounts with at least one device that opted in to the given type. */
    public List<String> steamIdsWith(PushType type) {
        return repository.findAll().stream().filter(d -> d.wants(type))
                .map(DeviceToken::getSteam64id).distinct().toList();
    }

    /** Removes the device only if it belongs to the caller. */
    public boolean unregister(String steamId, String token) {
        Optional<DeviceToken> device = repository.findById(token).filter(d -> d.getSteam64id().equals(steamId));
        device.ifPresent(repository::delete);
        return device.isPresent();
    }

    /** Drops a token the push service reported as no longer valid. */
    public void removeToken(String token) {
        repository.findById(token).ifPresent(repository::delete);
    }
}
