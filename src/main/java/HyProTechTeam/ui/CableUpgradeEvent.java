package HyProTechTeam.ui;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.simple.StringCodec;

public class CableUpgradeEvent {
    public static final BuilderCodec<CableUpgradeEvent> CODEC =
            BuilderCodec.<CableUpgradeEvent>builder(CableUpgradeEvent.class, CableUpgradeEvent::new)
                    .append(new KeyedCodec<>("Action", new StringCodec()),
                            (event, value) -> event.action = value,
                            event -> event.action)
                    .add()
                    .build();

    private String action;

    public String getAction() {
        return action;
    }
}
