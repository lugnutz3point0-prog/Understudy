package dev.understudy.compat;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import dev.understudy.Config;
import dev.understudy.UnderstudyMod;

/** Loaded only by Simple Voice Chat, through the "voicechat" entrypoint. Counts packets; never decodes them. */
public final class VoicePlugin implements VoicechatPlugin {
    @Override
    public String getPluginId() {
        return UnderstudyMod.ID;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, event -> {
            VoicechatConnection sender = event.getSenderConnection();
            if (Config.listenToVoiceChat && sender != null) VoiceActivity.heard(sender.getPlayer().getUuid());
        });
    }
}
