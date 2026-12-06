package me.blockcraft.lobby.cosmetic;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.display.LocalizedText;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.lobby.LobbyPermissions;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Leashed baby animals that follow their owner; one per player. */
public final class Pets {

    private final Messages messages;
    private record Pet(UUID entity, TextDisplay label) { }

    private final Map<UUID, Pet> petByOwner = new HashMap<>();

    public Pets(Messages messages) {
        this.messages = messages;
    }

    public Optional<PetType> of(Player owner) {
        return entity(owner).flatMap(PetType::of);
    }

    public Optional<Location> location(Player owner) {
        return entity(owner).map(Entity::getLocation);
    }

    /** {@link Player#getName()} is the nick while one is worn, which may be applied after the pet spawned. */
    public void rename(Player owner) {
        Optional.ofNullable(petByOwner.get(owner.getUniqueId())).filter(pet -> pet.label().isValid())
                .ifPresent(pet -> LocalizedText.update(pet.label(), language -> name(owner, language)));
    }

    private Optional<Entity> entity(Player owner) {
        return Optional.ofNullable(petByOwner.get(owner.getUniqueId())).map(Pet::entity).map(Bukkit::getEntity).filter(Entity::isValid);
    }

    private Component name(Player owner, Language language) {
        return messages.forLanguage(language).get("pets.entity-name", Placeholder.unparsed("player", owner.getName()));
    }

    /**
     * Brings the world in line with the owner's chosen pet: spawns it if it is missing, removes one they no longer have.
     * A vanished owner has none, since an animal trotting after nobody would show where they stand.
     */
    public void sync(Player owner) {
        var api = BlockcraftApi.get();
        var chosen = api.settings().get(owner, PlayerSetting.PET).flatMap(PetType::byKey)
                .filter(ignored -> owner.hasPermission(LobbyPermissions.PREMIUM) && !api.isVanished(owner));
        if (!chosen.equals(of(owner))) {
            release(owner.getUniqueId());
            chosen.ifPresent(type -> spawn(owner, type));
        }
    }

    private void spawn(Player owner, PetType type) {
        Animals pet = owner.getWorld().spawn(owner.getLocation(), type.entityClass(), animal -> {
            animal.setPersistenceRequired(false);
            animal.setPersistent(false);
            if (type.baby()) {
                animal.setBaby();
            }
        });
        pet.setLeashHolder(owner);
        var label = LocalizedText.follow(pet, language -> name(owner, language), viewer -> viewer.canSee(owner));
        petByOwner.put(owner.getUniqueId(), new Pet(pet.getUniqueId(), label));
    }

    public boolean isOwner(Player player, Entity pet) {
        return Optional.ofNullable(petByOwner.get(player.getUniqueId()))
                .filter(owned -> pet.getUniqueId().equals(owned.entity())).isPresent();
    }

    public Optional<UUID> ownerOf(Entity pet) {
        return petByOwner.entrySet().stream()
                .filter(entry -> entry.getValue().entity().equals(pet.getUniqueId()))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    public void release(UUID owner) {
        var owned = petByOwner.remove(owner);
        if (owned != null) {
            owned.label().remove();
            Entity pet = Bukkit.getEntity(owned.entity());
            if (pet != null) {
                pet.remove();
            }
        }
    }
}
