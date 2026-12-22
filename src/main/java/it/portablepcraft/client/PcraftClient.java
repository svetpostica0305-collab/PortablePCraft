package it.portablepcraft.client;

import it.portablepcraft.Net;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.text.Text;

public class PcraftClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Net.STATE, (client, handler, buf, sender) -> {
            boolean open = buf.readBoolean();
            CompoundTag t = buf.readCompoundTag();
            client.execute(() -> {
                if (open) client.openScreen(new OsScreen(t));
                else if (client.currentScreen instanceof OsScreen) ((OsScreen) client.currentScreen).update(t);
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(Net.MSG, (client, handler, buf, sender) -> {
            Text text = buf.readText();
            client.execute(() -> {
                if (client.currentScreen instanceof OsScreen) ((OsScreen) client.currentScreen).message(text.getString());
            });
        });
    }
}
