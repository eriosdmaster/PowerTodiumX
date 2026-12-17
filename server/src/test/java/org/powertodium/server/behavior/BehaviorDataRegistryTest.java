package org.powertodium.server.behavior;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class BehaviorDataRegistryTest {
    @TempDir Path temp;
    @Test void loadsAndRollsWeightedLootTables() throws Exception {
        Path pack=temp.resolve("demo");Path loot=pack.resolve("loot_tables/entities");Files.createDirectories(loot);
        Files.writeString(pack.resolve("manifest.json"),"{\"header\":{\"name\":\"Demo\"},\"modules\":[]}");
        Files.writeString(loot.resolve("zombie.json"),"{\"pools\":[{\"rolls\":1,\"entries\":[{\"type\":\"item\",\"name\":\"minecraft:rotten_flesh\",\"weight\":1,\"functions\":[{\"function\":\"set_count\",\"count\":2}]}]}]}");
        LootTableRegistry registry=new LootTableRegistry();registry.load(pack);
        var drops=registry.roll("demo:entities/zombie",new Random(4));
        assertEquals(1,drops.size());assertEquals("minecraft:rotten_flesh",drops.get(0).identifier());assertEquals(2,drops.get(0).count());
        assertEquals("demo:entities/zombie",registry.resolveReference("loot_tables/entities/zombie.json"));
    }
    @Test void loadsShapelessRecipeAndMatchesIngredientCounts() throws Exception {
        Path pack=temp.resolve("demo");Path recipes=pack.resolve("recipes");Files.createDirectories(recipes);
        Files.writeString(recipes.resolve("planks.json"),"{\"minecraft:recipe_shapeless\":{\"description\":{\"identifier\":\"demo:planks\"},\"ingredients\":[{\"item\":\"minecraft:log\"}],\"result\":{\"item\":\"minecraft:planks\",\"count\":4}}}");
        RecipeRegistry registry=new RecipeRegistry();registry.load(pack);
        var recipe=registry.findMatch(java.util.Arrays.asList("minecraft:log",null,null,null));
        assertTrue(recipe.isPresent());assertEquals("minecraft:planks",recipe.get().result());assertEquals(4,recipe.get().count());
    }

@Test void matchesShapedRecipeAtOffsetAndMirrored() throws Exception {
        Path pack=temp.resolve("shaped");Path recipes=pack.resolve("recipes");Files.createDirectories(recipes);
        Files.writeString(recipes.resolve("stick.json"),"{\"minecraft:recipe_shaped\":{\"description\":{\"identifier\":\"demo:stick\"},\"pattern\":[\"P\",\"P\"],\"key\":{\"P\":{\"item\":\"minecraft:planks\"}},\"result\":{\"item\":\"minecraft:stick\",\"count\":4}}}");
        RecipeRegistry registry=new RecipeRegistry();registry.load(pack);
        assertTrue(registry.findMatch(Arrays.asList(null,"minecraft:planks",null,null,"minecraft:planks",null,null,null,null)).isPresent());
    }
}
