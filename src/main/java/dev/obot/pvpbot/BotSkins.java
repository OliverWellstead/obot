package dev.obot.pvpbot;

import java.util.UUID;

import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Mannequin;

/**
 * The skins used by every bot: Dumb Steve normally, Matt for the unbeatable bots.
 *
 * The values below are signed Minecraft texture properties for the two skin
 * images. Vanilla clients reject unsigned or non-Mojang skin URLs and show the
 * default Alex skin instead, so the signed values must be kept as they are.
 */
public final class BotSkins {

    private static final String DUMB_STEVE_VALUE =
            "ewogICJ0aW1lc3RhbXAiIDogMTc5NTg2MDg2MDQ1MSwKICAicHJvZmlsZUlkIiA6ICJlMzViZmUxZDU4NmU0NmY0OTU2ZWE3MTMw" +
            "OWU3OGE3OSIsCiAgInByb2ZpbGVOYW1lIiA6ICJtdjFmb3JldmVyIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAi" +
            "dGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90" +
            "ZXh0dXJlL2Q3YjNkMTQxOGFkM2Y4ZDM4MDk5MDM5MDBlMDVhZTM5YTRkOTQ5MzEyZWZiNWYxYzlhYjJkZjUwM2IwNGQ3NCIKICAg" +
            "IH0KICB9Cn0=";

    private static final String DUMB_STEVE_SIGNATURE =
            "tlXUm0q1hbXV1DNmTizDk3HcnYR4VFKetbu0cmCwPfqqdCxF33QD8VzTliz479GJpGi0zcCbwN0h3/KViHjEHXGQCRWJ5+v+zNpU" +
            "XG2cWdZzG/pBWFX4ic38zshDkYdwHoZsKVxqYz3axUkUes0f/BmNgl4DLT1WLfFSz5kTBuEkoAAw+wzqBwQM430k/41JIcaEHU/e" +
            "vETE4qcViUEzVGhL7DURedkVqhNC/NII4bHwUrGYewg3AcJ0KOqDUInqGr1orbYHYYL3PE+/2Se5KOld3jjpoY/OmLr+q4b8gwf+" +
            "5sef2WyZtzxn55vUSqdDSYstMtI3TEqjGpycFTVaPLv21Whb5KnCiRN3YE5oLTFPk3x8E3ODBSrA6K4IePj3a7X3fbK/EN/EmKxU" +
            "eFTtyEKPRPY0yIC8tkE72CNKU+2vJNYGJEWDgcHt9TiuiH7l0Sy63qvCeHC11CUaeUdJxydA44Y/MxSOEcRg7Hb0u1oUj3RG69SY" +
            "BtArTd5y9SHkSEco8hXDPs57o7nAYuRt05IrV4nln0kUEPMMWuLBVTvEU8NWx3jb/ue7dnnybNH7rD7lHU8xRVhvKW0Wg1JgfNOV" +
            "+rt3TJbFqUw9zhz/ju+fepiab5fNV8VSkQgeYF3rz7VP69DF/fOXfwa1SMR2iULDdJ51JGCh/2cNcc0C8ww=";

    private static final String MATT_VALUE =
            "ewogICJ0aW1lc3RhbXAiIDogMTc5NzU0OTUyMzYwNiwKICAicHJvZmlsZUlkIiA6ICIxMTM0OTAxMTU3ZTE0Yzg0OTE1YTNjMGY3" +
            "M2RmYzM0NSIsCiAgInByb2ZpbGVOYW1lIiA6ICJab2xlZWV5IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4" +
            "dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0" +
            "dXJlLzIzNjRiOTgwNjJiODk3NmVlM2U1YzMxNTg4M2I4OTYzOTQwZGY5YmIxNDUxMzI1ZTJlOTdjNmU0ZDcwNjI5NGEiLAogICAg" +
            "ICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==";

    private static final String MATT_SIGNATURE =
            "UBCw5YqTVrz4MmvbhexKq4L6yPhVWEAznCsEhCQeLnyxqxYd/OUHfQqmTT03Q1lnHDpHHcRH3Z+wdxHZZ8puZcg6ktD51P41butY" +
            "HeqJGnC2uC1QmJ/jzcFtH11KzFPA7a5YD3xRtUwk/PmdIQM8l/UvELhQqMIrqdlCZmYlqvJWyXFzBbF9N9YPu8nILTVCF5tUdqHM" +
            "oXKyg7fFUNW4zj1yoL2nT4f0srwrVfd2vpgsfvGZBoJrNfJAgeCvhrdxOnV/KQmLdUfbCSUouW3lZeBo71UtqWfLsOFCwRD9v09v" +
            "NSJLCJhBYxzrJh5XQfCMRiwTycyQSMasRhJ3c3VBjB0JTONSLJFbNfy/mWqUkWfoNBMy6FwvLhTFpl9JIil9DMLrnnwzkYZA7DZv" +
            "A3IL0nFBF4NVibFS27fUhnU7ElbvCIXMfWuDoJJZcBVXyQo1Ls1QnlHE83LgJmE6JPsy6mAPr4Yp5LV9F7uhGj/z/Y3nFFgu7kxp" +
            "eoPq7ZnoFG59f6B0qyAmPBnRC74IDTpz2cTpg/nNvRYaL68Bg7FOXyjApSM+tc8GXr0qitXH/AUVW9J/m3OjGrGio/CX0HWQ65G0" +
            "IzI34JS+uhNtjgGTrCrS2NSrYUL/78Hw8GkTcz/QzPiiEgUl9nDbA+rhZrILeciXKniU8XQRtMUds8IAssc=";

    private static final ResolvableProfile DUMB_STEVE = profile(
            "DumbSteve", "d7b3d141-8ad3-f8d3-8099-03900e05ae39", DUMB_STEVE_VALUE, DUMB_STEVE_SIGNATURE);
    private static final ResolvableProfile MATT = profile(
            "matt", "2364b980-62b8-976e-e3e5-c315883b8963", MATT_VALUE, MATT_SIGNATURE);

    private BotSkins() {
    }

    /** Gives the mannequin the normal skin or, for an unbeatable bot, the matt skin. */
    public static void apply(Mannequin mannequin, boolean unbeatable) {
        mannequin.setProfile(unbeatable ? MATT : DUMB_STEVE);
        // Keep the description empty: the name tag flickers to "matt" at the
        // start of the fight, so it must not stay on screen the whole time.
        mannequin.setDescription(Component.empty());
    }

    private static ResolvableProfile profile(String name, String uuid, String value, String signature) {
        return ResolvableProfile.resolvableProfile()
                .name(name)
                .uuid(UUID.fromString(uuid))
                .addProperty(new ProfileProperty("textures", value, signature))
                .build();
    }
}
