module cz.cvut.fel.rummydev.rummy_semproj {
    requires transitive javafx.graphics;
    requires javafx.controls;
    requires java.desktop;

    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.bootstrapfx.core;
    requires com.fasterxml.jackson.databind;
    requires org.slf4j;
    requires ch.qos.logback.classic;
    requires static org.jetbrains.annotations;
    
    exports cz.cvut.fel.rummydev.rummy.core;
    exports cz.cvut.fel.rummydev.rummy.core.meld;
    exports cz.cvut.fel.rummydev.rummy.core.player;
    exports cz.cvut.fel.rummydev.rummy.gui;
    exports cz.cvut.fel.rummydev.rummy.net;

    opens cz.cvut.fel.rummydev.rummy.core to com.fasterxml.jackson.databind;
    opens cz.cvut.fel.rummydev.rummy.net to com.fasterxml.jackson.databind;
}