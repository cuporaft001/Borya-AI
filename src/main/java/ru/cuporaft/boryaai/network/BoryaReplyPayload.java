package ru.cuporaft.boryaai.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Client-to-server text that the real McFriend Borya should speak in her native bubble. */
public record BoryaReplyPayload(String entityUuid, String text) implements CustomPayload {
    public static final Id<BoryaReplyPayload> ID =
            new Id<>(Identifier.of("borya_ai", "borya_reply"));

    public static final PacketCodec<RegistryByteBuf, BoryaReplyPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.STRING, BoryaReplyPayload::entityUuid,
            PacketCodecs.STRING, BoryaReplyPayload::text,
            BoryaReplyPayload::new
    );

    public BoryaReplyPayload {
        entityUuid = entityUuid == null ? "" : entityUuid;
        text = text == null ? "" : text.strip();
        if (entityUuid.length() > 40) entityUuid = "";
        if (text.length() > 900) text = text.substring(0, 900);
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
