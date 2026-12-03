package ua.kpi.ircclient.ui.controller;

import static ua.kpi.ircclient.service.IrcClientService.tr;
import static ua.kpi.ircclient.ui.controller.MainController.key;

import ua.kpi.ircclient.service.IrcClientService;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextInputDialog;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;


final class MemberPanel {

    private static final String MEMBER_PREFIXES = "~&@%+";

    private final MainController ui;
    private final ListView<String> memberList;
    private final SplitPane splitPane;
    private final VBox membersPane;
    private final CheckMenuItem showMembersItem;
    private final Map<String, ObservableList<String>> members = new HashMap<>();
    private final ObservableList<String> noMembers = FXCollections.observableArrayList();

    MemberPanel(MainController ui, ListView<String> memberList, SplitPane splitPane, VBox membersPane,
                CheckMenuItem showMembersItem) {
        this.ui = ui;
        this.memberList = memberList;
        this.splitPane = splitPane;
        this.membersPane = membersPane;
        this.showMembersItem = showMembersItem;
        memberList.setItems(noMembers);
        memberList.setCellFactory(list -> new ChatCells.MemberCell());
        memberList.setContextMenu(buildMenu());
        // подвійне клацання - приватний діалог з учасником
        memberList.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) {
                withMember(this::openQuery);
            }
        });
    }

    void show(String buffer) {
        memberList.setItems(listFor(buffer));
    }

    void updateVisibility(String activeBuffer) {
        boolean show = showMembersItem.isSelected() && activeBuffer != null
                && IrcClientService.isChannelName(activeBuffer);
        boolean shown = splitPane.getItems().contains(membersPane);
        if (show && !shown) {
            splitPane.getItems().add(membersPane);
            splitPane.setDividerPosition(1, 0.83);
        } else if (!show && shown) {
            splitPane.getItems().remove(membersPane);
        }
    }

    ObservableList<String> listFor(String buffer) {
        return buffer != null && IrcClientService.isChannelName(buffer) ? of(buffer) : noMembers;
    }

    ObservableList<String> of(String buffer) {
        return members.computeIfAbsent(key(buffer), k -> FXCollections.observableArrayList());
    }

    List<String> nicks(String buffer) {
        List<String> nicks = new ArrayList<>();
        of(buffer).forEach(member -> nicks.add(stripPrefix(member)));
        return nicks;
    }

    void add(String buffer, String nick) {
        ObservableList<String> list = of(buffer);
        if (list.stream().noneMatch(member -> stripPrefix(member).equalsIgnoreCase(nick))) {
            list.add(nick);
            FXCollections.sort(list, memberOrder());
            ui.updateHeader();
        }
    }

    boolean remove(String buffer, String nick) {
        if (nick == null) {
            return false;
        }
        boolean removed = of(buffer).removeIf(member -> stripPrefix(member).equalsIgnoreCase(nick));
        if (removed) {
            ui.updateHeader();
        }
        return removed;
    }

    boolean rename(String buffer, String oldNick, String newNick) {
        ObservableList<String> list = of(buffer);
        for (int i = 0; i < list.size(); i++) {
            String member = list.get(i);
            if (stripPrefix(member).equalsIgnoreCase(oldNick)) {
                String prefix = member.substring(0, member.length() - stripPrefix(member).length());
                list.set(i, prefix + newNick);
                FXCollections.sort(list, memberOrder());
                return true;
            }
        }
        return false;
    }

    void setAll(String buffer, List<String> names) {
        ObservableList<String> list = of(buffer);
        list.setAll(names);
        FXCollections.sort(list, memberOrder());
        ui.updateHeader();
    }

    void forget(String buffer) {
        members.remove(key(buffer));
    }

    void clearAll() {
        members.clear();
    }

    void emptyAll() {
        members.values().forEach(List::clear);
    }

    void refreshMenu() {
        memberList.setContextMenu(buildMenu());
    }

    private static String stripPrefix(String member) {
        int i = 0;
        while (i < member.length() && MEMBER_PREFIXES.indexOf(member.charAt(i)) >= 0) {
            i++;
        }
        return member.substring(i);
    }

    private static Comparator<String> memberOrder() {
        return Comparator.<String>comparingInt(member -> member.isEmpty() ? 9
                        : MEMBER_PREFIXES.indexOf(member.charAt(0)) >= 0 ? MEMBER_PREFIXES.indexOf(member.charAt(0)) : 9)
                .thenComparing(member -> stripPrefix(member).toLowerCase(Locale.ROOT));
    }

    private ContextMenu buildMenu() {
        MenuItem query = new MenuItem(tr("Приватне повідомлення"));
        query.setOnAction(e -> withMember(this::openQuery));
        MenuItem whois = new MenuItem(tr("Інформація (WHOIS)"));
        whois.setOnAction(e -> withMember(nick -> {
            ui.showCommandHint("/whois " + nick, "WHOIS " + nick);
            ui.run(() -> ui.getService().sendCommand("WHOIS", nick));
        }));
        MenuItem op = new MenuItem(tr("Надати права оператора (+o)"));
        op.setOnAction(e -> withMember(nick -> channelMode("/op", "+o", nick)));
        MenuItem deop = new MenuItem(tr("Зняти права оператора (-o)"));
        deop.setOnAction(e -> withMember(nick -> channelMode("/deop", "-o", nick)));
        MenuItem voice = new MenuItem(tr("Надати голос (+v)"));
        voice.setOnAction(e -> withMember(nick -> channelMode("/voice", "+v", nick)));
        MenuItem devoice = new MenuItem(tr("Зняти голос (-v)"));
        devoice.setOnAction(e -> withMember(nick -> channelMode("/devoice", "-v", nick)));
        MenuItem kick = new MenuItem(tr("Вигнати…"));
        kick.setOnAction(e -> withMember(this::kickWithReason));
        MenuItem ban = new MenuItem(tr("Заблокувати (+b)"));
        ban.setOnAction(e -> withMember(nick -> channelMode("/ban", "+b", CommandHandler.banMask(nick))));
        MenuItem kickBan = new MenuItem(tr("Заблокувати й вигнати"));
        kickBan.setOnAction(e -> withMember(nick -> {
            String channel = ui.getActiveBuffer();
            String mask = CommandHandler.banMask(nick);
            ui.showCommandHint("/kickban " + nick, "MODE " + channel + " +b " + mask
                    + ", KICK " + channel + " " + nick + " :" + nick);
            ui.run(() -> ui.getService().sendCommand("MODE", ui.requireChannel(), "+b", mask));
            ui.run(() -> ui.getService().sendCommand("KICK", channel, nick, nick));
        }));
        return new ContextMenu(query, whois, new SeparatorMenuItem(), op, deop, voice, devoice,
                new SeparatorMenuItem(), kick, ban, kickBan);
    }

    private void withMember(Consumer<String> action) {
        String member = memberList.getSelectionModel().getSelectedItem();
        if (member != null) {
            action.accept(stripPrefix(member));
        }
    }

    private void openQuery(String nick) {
        ui.showCommandHint("/query " + nick, null);
        ui.openBuffer(nick, true);
    }

    private void kickWithReason(String nick) {
        String channel = ui.getActiveBuffer();
        TextInputDialog dialog = new TextInputDialog("");
        dialog.setTitle(tr("Вигнати учасника"));
        dialog.setHeaderText(tr("Вигнати {0} з каналу {1}", nick, channel));
        dialog.setContentText(tr("Причина:"));
        ui.getSettings().styleDialog(dialog);
        dialog.showAndWait().ifPresent(reason -> {
            String text = reason.isBlank() ? nick : reason.trim();
            ui.showCommandHint("/kick " + nick + (reason.isBlank() ? "" : " " + text),
                    "KICK " + channel + " " + nick + " :" + text);
            ui.run(() -> ui.getService().sendCommand("KICK", channel, nick, text));
        });
    }

    private void channelMode(String command, String mode, String argument) {
        ui.showCommandHint(command + " " + argument,
                "MODE " + ui.getActiveBuffer() + " " + mode + " " + argument);
        ui.run(() -> ui.getService().sendCommand("MODE", ui.requireChannel(), mode, argument));
    }
}
