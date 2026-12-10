package com.tik.zbb.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ParseBox;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.arguments.ValidationWrapper;
import net.minecraft.commands.suggestions.CustomSuggestion;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.flag.FeatureFlags;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ZbbConfigCommandTest
{
    private static ParseContext parseContext;
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private ParseBox parseBox;

    @BeforeAll
    static void bootstrapMinecraft()
    {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        parseContext = new ParseContext.Simple(
                PermissionSet.ALL_PERMISSIONS,
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
                FeatureFlags.REGISTRY.allFlags(),
                ValidationWrapper.Provider.LAZY);
    }

    @BeforeEach
    void registerCommand()
    {
        dispatcher = new CommandDispatcher<>();
        ZbbConfigCommand.register(dispatcher);
        parseBox = ParseBox.fromFullTree(dispatcher);
    }

    @Test
    void commandTreeIsAcceptedByMinecraftSuggestionSystem()
    {
        assertDoesNotThrow(() -> SuggestionBox.fromFullTree(dispatcher).dumpReport());
    }

    @Test
    void configRequiresGamemasterPermission()
    {
        ParseContext withoutPermissions = new ParseContext.Simple(
                PermissionSet.NO_PERMISSIONS,
                parseContext.holderGetters(),
                parseContext.enabledFeatures(),
                ValidationWrapper.Provider.LAZY);

        assertThrows(CommandSyntaxException.class, () -> parseBox.parse("zbb config reload", withoutPermissions).unpack());
        assertParses("zbb config reload");
    }

    @Test
    void valueCommandsTakeValuesWithoutAMode()
    {
        assertParses("zbb config set ai.alwaysSeeNearestPlayer true");
        assertParses("zbb config add ai.affectedEntityIdList minecraft:zombie");
        assertParses("zbb config remove ai.affectedEntityIdList minecraft:zombie");
        assertDoesNotParse("zbb config set ai.alwaysSeeNearestPlayer persistent true");
    }

    @Test
    void setGrammarComesFromSchemaAndUsesTypedArguments()
    {
        CommandNode<CommandSourceStack> set = configCommand("set");
        assertNull(set.getChild("path"));

        assertInstanceOf(BooleanArgument.class, argumentType(set, "ai.alwaysSeeNearestPlayer", "boolean"));
        assertInstanceOf(IntegerArgument.class, argumentType(set, "balance.dangerousBlocksSearchRadius", "integer"));
        assertDoesNotParse("zbb config set balance.dangerousBlocksSearchRadius -1");
        assertParses("zbb config set balance.dangerousBlocksSearchRadius 0");
        assertParses("zbb config set balance.dangerousBlocksSearchRadius 16");
        assertDoesNotParse("zbb config set balance.dangerousBlocksSearchRadius 17");
        assertInstanceOf(ResourceArgument.class, argumentType(set, "blocks.fallbackPlaceBlockId", "id"));
    }

    @Test
    void mapSetTakesSuggestedRegistryKeyThenTypedValue()
    {
        assertParses("zbb config set blocks.dimensionPlaceBlockIdMap minecraft:overworld minecraft:dirt");
        assertParses("zbb config set blocks.mobPlaceBlockIdOverrideMap minecraft:zombie minecraft:stone");
        assertParses("zbb config set balance.blockDamage.blockHealthOverrideMap minecraft:stone 20");
        assertDoesNotParse("zbb config set blocks.dimensionPlaceBlockIdMap minecraft:overworld=minecraft:dirt");

        CommandNode<CommandSourceStack> map = configCommand("set").getChild("blocks.dimensionPlaceBlockIdMap");
        assertInstanceOf(DimensionArgument.class, argumentType(map.getChild("key")));
        assertInstanceOf(ResourceArgument.class, argumentType(map.getChild("key").getChild("id")));
    }

    @Test
    void setIsNotExposedForLists()
    {
        assertNull(configCommand("set").getChild("ai.affectedEntityIdList"));
        assertNull(configCommand("set").getChild("ai.ignoreBuildEntityIdList"));
    }

    @Test
    void collectionCommandsExposeSchemaPathsLikeSet()
    {
        assertNull(configCommand("add").getChild("path"));
        assertNull(configCommand("remove").getChild("path"));
        assertNotNull(configCommand("add").getChild("ai.affectedEntityIdList"));
        assertNotNull(configCommand("remove").getChild("blocks.dimensionPlaceBlockIdMap"));
        assertNull(configCommand("add").getChild("ai.alwaysSeeNearestPlayer"));
    }

    @Test
    void mapAddTakesSuggestedRegistryKeyThenTypedValue()
    {
        assertParses("zbb config add blocks.dimensionPlaceBlockIdMap minecraft:overworld minecraft:stone");
        assertDoesNotParse("zbb config add blocks.dimensionPlaceBlockIdMap minecraft:overworld=minecraft:stone");
    }

    @Test
    void mapRemoveAcceptsOnlyTypedKey()
    {
        assertParses("zbb config remove blocks.dimensionPlaceBlockIdMap minecraft:overworld");
        assertDoesNotParse("zbb config remove blocks.dimensionPlaceBlockIdMap minecraft:overworld=minecraft:stone");
        assertDoesNotParse("zbb config remove blocks.dimensionPlaceBlockIdMap minecraft:overworld minecraft:stone");

        Object type = argumentType(configCommand("remove"), "blocks.dimensionPlaceBlockIdMap", "key");
        assertInstanceOf(IdentifierArgument.class, type);
    }

    @Test
    void mapRemoveAcceptsKeysMissingFromTheRegistry()
    {
        assertParses("zbb config remove blocks.mobPlaceBlockIdOverrideMap removed_mod:zombie");
        assertDoesNotParse("zbb config set blocks.mobPlaceBlockIdOverrideMap removed_mod:zombie minecraft:stone");
    }

    @Test
    void patternListsAcceptCodecCategoriesAndSuggestMobCategories() throws CommandSyntaxException
    {
        assertParses("zbb config add ai.ignoreBreakEntityIdList @MONSTER");
        assertParses("zbb config remove ai.ignoreBreakEntityIdList !@CREATURE");

        assertTrue(patternSuggestions("ai.ignoreBreakEntityIdList", "@m").contains("@monster"));
        assertTrue(patternSuggestions("ai.ignoreBreakEntityIdList", "!@m").contains("@monster"));
        assertFalse(patternSuggestions("blocks.dangerousBlockIdList", "@m").contains("@monster"));
    }
    @Test
    void wildcardIsPartOfPatternInsteadOfSuggestionModifier()
    {
        assertEquals(0, ZbbConfigCommand.patternValueOffset("*:zombie", 0));
        assertEquals(1, ZbbConfigCommand.patternValueOffset("!*:zombie", 0));
        assertEquals(0, ZbbConfigCommand.patternValueOffset("@monster", 0));
    }

    @Test
    void mapEntrySetPreservesOtherKeysAndReplacesOnlyTargetValue()
    {
        java.util.Map<String, Object> updated = ZbbConfigCommand.mapWithEntry(
                java.util.Map.of("minecraft:overworld", "minecraft:stone", "minecraft:the_nether", "minecraft:netherrack"),
                "minecraft:overworld",
                "minecraft:dirt");

        assertEquals(java.util.Map.of(
                "minecraft:overworld", "minecraft:dirt",
                "minecraft:the_nether", "minecraft:netherrack"), updated);
    }

    @Test
    void commandsWithoutValuesDoNotRequireAMode()
    {
        assertParses("zbb config clear ai.affectedEntityIdList");
        assertParses("zbb config reset *");
        assertDoesNotParse("zbb config reset all");
        assertParses("zbb config reset ai.alwaysSeeNearestPlayer");
        assertNull(configCommand("clear").getChild("ai.alwaysSeeNearestPlayer"));
    }

    private void assertParses(String command)
    {
        assertDoesNotThrow(() -> parseBox.parse(command, parseContext).unpack());
    }

    private void assertDoesNotParse(String command)
    {
        assertThrows(CommandSyntaxException.class, () -> parseBox.parse(command, parseContext).unpack());
    }

    private List<String> patternSuggestions(String path, String input) throws CommandSyntaxException
    {
        ArgumentCommandNode<CommandSourceStack, ?> entry =
                (ArgumentCommandNode<CommandSourceStack, ?>) configCommand("add").getChild(path).getChild("entry");
        ServerOnlyCustomSuggestion suggestion = assertInstanceOf(ServerOnlyCustomSuggestion.class,
                CustomSuggestion.unwrapOrThrow(entry.getCustomSuggestions()));
        SuggestionContext source = (SuggestionContext) Proxy.newProxyInstance(
                SuggestionContext.class.getClassLoader(),
                new Class<?>[]{SuggestionContext.class},
                (proxy, method, arguments) -> Suggestions.empty());

        return suggestion.generate(
                        null,
                        new CommandContextBuilder<>(new CommandDispatcher<>(), source, new RootCommandNode<>(), 0).build(input),
                        new SuggestionsBuilder(input, 0))
                .join().getList().stream().map(Suggestion::getText).toList();
    }
    private void assertNoModeNamesUnderValueCommand(String command)
    {
        String path = command.equals("set") ? "ai.alwaysSeeNearestPlayer" : "ai.affectedEntityIdList";
        CommandNode<CommandSourceStack> pathNode = configCommand(command).getChild(path);

        assertNotNull(pathNode);
        assertNull(pathNode.getChild("persistent"));
        assertNull(pathNode.getChild("runtime_only"));
    }

    private CommandNode<CommandSourceStack> configCommand(String command)
    {
        return dispatcher.getRoot()
                .getChild("zbb")
                .getChild("config")
                .getChild(command);
    }

    private Object argumentType(CommandNode<CommandSourceStack> parent, String path, String argument)
    {
        return argumentType(parent.getChild(path).getChild(argument));
    }

    private Object argumentType(CommandNode<CommandSourceStack> node)
    {
        return SerializableArgument.unwrapOrThrow(((ArgumentCommandNode<?, ?>) node).getType());
    }
}
