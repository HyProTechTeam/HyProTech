package HyProTechTeam.ui;

import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.simple.StringCodec;

public final class ChangelogEvent {
    public static final BuilderCodec<ChangelogEvent> CODEC =
            BuilderCodec.<ChangelogEvent>builder(ChangelogEvent.class, ChangelogEvent::new)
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
