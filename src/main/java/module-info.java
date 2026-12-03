module ircclient {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.sql;
    requires org.xerial.sqlitejdbc;

    opens ua.kpi.ircclient.ui to javafx.fxml;
    opens ua.kpi.ircclient.ui.controller to javafx.fxml;

    exports ua.kpi.ircclient.app;
}
