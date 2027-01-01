package net.xlebupaksa.backutils.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Holds one manager per database file and initialises them together. */
public class BackUtilsData {

    private final NameData nameData;
    private final ChatData chatData;
    private final LogData logData;
    private final ActiveData activeData;
    private final SilenceData silenceData;
    private final MusicZoneData musicZoneData;
    private final EffectData effectData;
    private final NoteData noteData;
    private final TabHiddenData tabHiddenData;

    public BackUtilsData(Path worldPath) {
        Path dbDir = worldPath.resolve("serverconfig").resolve("backutils");
        try {
            Files.createDirectories(dbDir);
        } catch (IOException e) {
            throw new RuntimeException("Could not create backutils dir", e);
        }

        this.nameData = new NameData(worldPath);
        this.chatData = new ChatData(worldPath);
        this.logData = new LogData(worldPath);
        this.activeData = new ActiveData(worldPath);
        this.silenceData = new SilenceData(worldPath);
        this.musicZoneData = new MusicZoneData(worldPath);
        this.effectData = new EffectData(worldPath);
        this.noteData = new NoteData(worldPath);
        this.tabHiddenData = new TabHiddenData(worldPath);

        try {
            initAll();
        } catch (RuntimeException e) {
            // A database that will not open leaves nothing to keep: close what did open, so a
            // failed start does not hold the files of the half that came before it.
            close();
            throw e;
        }
    }

    public void initAll() {
        nameData.initDb();
        chatData.initDb();
        logData.initDb();
        activeData.initDb();
        silenceData.initDb();
        musicZoneData.initDb();
        effectData.initDb();
        noteData.initDb();
        tabHiddenData.initDb();
    }

    /**
     * Closes every manager's connection. Called when the server stops: the connections are kept
     * between statements now, so leaving them open would leave eight files held by a server that no
     * longer exists. Each manager opens a new one if it is used again.
     */
    public void close() {
        nameData.close();
        chatData.close();
        logData.close();
        activeData.close();
        silenceData.close();
        musicZoneData.close();
        effectData.close();
        noteData.close();
        tabHiddenData.close();
    }

    public NameData names() { return nameData; }
    public ChatData chats() { return chatData; }
    public LogData logs() { return logData; }
    public ActiveData active() { return activeData; }
    public SilenceData silences() { return silenceData; }
    public MusicZoneData musicZones() { return musicZoneData; }
    public EffectData effects() { return effectData; }
    public NoteData notes() { return noteData; }
    public TabHiddenData tabHidden() { return tabHiddenData; }
}