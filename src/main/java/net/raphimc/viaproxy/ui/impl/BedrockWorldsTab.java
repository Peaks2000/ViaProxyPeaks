package net.raphimc.viaproxy.ui.impl;

import com.google.common.net.HostAndPort;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.saves.impl.accounts.BedrockAccount;
import net.raphimc.viaproxy.ui.I18n;
import net.raphimc.viaproxy.ui.UITab;
import net.raphimc.viaproxy.ui.ViaProxyWindow;
import net.raphimc.viaproxy.util.address.BedrockRakNetAddress;
import net.raphimc.viaproxy.util.address.NetherNetLanAddress;
import net.raphimc.viaproxy.util.address.NetherNetXboxAddress;
import net.raphimc.viaproxy.util.address.NetherNetXboxJsonRpcAddress;
import net.raphimc.viaproxy.util.bedrock.BedrockWorld;
import net.raphimc.viaproxy.util.bedrock.BedrockWorldDiscovery;
import net.raphimc.viaproxy.util.logging.Logger;

import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.net.SocketAddress;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

public final class BedrockWorldsTab extends UITab {

    private final boolean xbox;
    private final JComboBox<BedrockAccount> accounts = new JComboBox<>();
    private final DefaultListModel<BedrockWorld> worlds = new DefaultListModel<>();
    private final JList<BedrockWorld> results = new JList<>(this.worlds);
    private final JButton refresh = new JButton(I18n.get("bedrock.worlds.refresh"));
    private final JButton host = new JButton(I18n.get("bedrock.worlds.host"));
    private final JLabel status = new JLabel();
    private boolean busy;

    public BedrockWorldsTab(final ViaProxyWindow window, final boolean xbox) {
        super(window, xbox ? "xbox_worlds" : "lan_worlds");
        this.xbox = xbox;
        final JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEADING));
        if (xbox) {
            final JLabel accountLabel = new JLabel(I18n.get("bedrock.worlds.account"));
            accountLabel.setLabelFor(this.accounts);
            controls.add(accountLabel);
            this.accounts.setRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(final JList<?> list, final Object value, final int index, final boolean selected, final boolean focus) {
                    final String text = value instanceof BedrockAccount account ? account.getDisplayString()
                            : I18n.get("bedrock.worlds.pick_account");
                    return super.getListCellRendererComponent(list, text, index, selected, focus);
                }
            });
            controls.add(this.accounts);
            this.accounts.addActionListener(e -> {
                this.worlds.clear();
                this.status.setText(I18n.get(this.accounts.getSelectedItem() == null ? "bedrock.worlds.pick_account" : "bedrock.worlds.ready"));
                this.updateButtons();
            });
        }
        controls.add(this.refresh);
        controls.add(this.host);
        this.refresh.addActionListener(e -> this.discover());
        this.host.addActionListener(e -> this.hostSelected());
        this.results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        this.results.addListSelectionListener(e -> this.updateButtons());
        this.results.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(final JList<?> list, final Object value, final int index, final boolean selected, final boolean focus) {
                final String text = value instanceof BedrockWorld world ? world.name() + " · " + world.owner() + " · " + world.version() : "";
                final JLabel label = (JLabel) super.getListCellRendererComponent(list, text, index, selected, focus);
                label.putClientProperty("html.disable", true);
                label.setText(text);
                return label;
            }
        });
        this.contentPane.setLayout(new BorderLayout(8, 8));
        this.contentPane.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        this.contentPane.add(controls, BorderLayout.NORTH);
        this.contentPane.add(new JScrollPane(this.results), BorderLayout.CENTER);
        this.contentPane.add(this.status, BorderLayout.SOUTH);
        this.status.setText(I18n.get(xbox ? "bedrock.worlds.pick_account" : "bedrock.worlds.ready"));
        this.updateButtons();
    }

    @Override
    protected void init(final JPanel contentPane) {
    }

    @Override
    protected void onTabOpened() {
        if (!this.xbox || this.busy) return;
        final BedrockAccount previous = (BedrockAccount) this.accounts.getSelectedItem();
        final DefaultComboBoxModel<BedrockAccount> model = new DefaultComboBoxModel<>();
        for (final Object account : ViaProxy.getSaveManager().accountsSave.getAccounts()) {
            if (account instanceof BedrockAccount bedrock) model.addElement(bedrock);
        }
        model.setSelectedItem(previous != null && model.getIndexOf(previous) >= 0 ? previous : null);
        this.accounts.setModel(model);
        if (this.accounts.getSelectedItem() == null) this.worlds.clear();
        this.status.setText(I18n.get(model.getSize() == 0 ? "bedrock.worlds.no_accounts"
                : this.accounts.getSelectedItem() == null ? "bedrock.worlds.pick_account" : "bedrock.worlds.ready"));
        this.updateButtons();
    }

    private void updateButtons() {
        final boolean canBrowse = !this.busy && (!this.xbox || this.accounts.getSelectedItem() != null);
        this.accounts.setEnabled(!this.busy);
        this.refresh.setEnabled(canBrowse);
        this.host.setEnabled(canBrowse && this.results.getSelectedValue() != null);
    }

    private void discover() {
        final BedrockAccount account = (BedrockAccount) this.accounts.getSelectedItem();
        this.worlds.clear();
        this.run("bedrock.worlds.searching", () -> this.xbox
                ? BedrockWorldDiscovery.discoverXboxFriends(account.getAuthManager())
                : BedrockWorldDiscovery.discoverLanWorlds(), this::showResults);
    }

    private void showResults(final List<BedrockWorld> found) {
        found.forEach(this.worlds::addElement);
        this.status.setText(I18n.get(found.isEmpty() ? "bedrock.worlds.empty" : "bedrock.worlds.choose"));
    }

    private void hostSelected() {
        final BedrockWorld world = this.results.getSelectedValue();
        final BedrockAccount account = (BedrockAccount) this.accounts.getSelectedItem();
        if (world == null || (this.xbox && account == null)) return;
        if (world.protocolVersion() > 0 && world.protocolVersion() != ProtocolConstants.BEDROCK_PROTOCOL_VERSION) {
            this.status.setText(I18n.get("bedrock.worlds.version", Integer.toString(world.protocolVersion()), Integer.toString(ProtocolConstants.BEDROCK_PROTOCOL_VERSION)));
            return;
        }
        if (account != null && world.connection().xboxSessionName() != null) {
            this.run("bedrock.worlds.joining", () -> BedrockWorldDiscovery.joinXboxSession(account.getAuthManager(), world.connection().xboxSessionName()),
                    nonce -> this.start(world.connection().withClientHostedNonce(nonce), account));
        } else {
            this.start(world.connection(), account);
        }
    }

    private void start(final BedrockWorld.Connection connection, final BedrockAccount account) {
        final String nonce = connection.clientHostedNonce();
        final SocketAddress target = switch (connection.type()) {
            case RAKNET -> {
                final HostAndPort address = HostAndPort.fromString(connection.address());
                yield new BedrockRakNetAddress(address.getHost(), address.getPort(), nonce);
            }
            case NETHERNET -> new NetherNetXboxAddress(connection.address(), nonce);
            case NETHERNET_JSON_RPC -> new NetherNetXboxJsonRpcAddress(connection.address(), nonce, connection.signalingId());
            case NETHERNET_DISCOVERY -> new NetherNetLanAddress(connection.discoveryAddress().getAddress(), connection.discoveryAddress().getPort(), nonce);
        };
        if (!this.viaProxyWindow.generalTab.hostBedrockWorld(target, account)) {
            this.status.setText(I18n.get("bedrock.worlds.proxy_busy"));
        }
    }

    private <T> void run(final String message, final Callable<T> work, final Consumer<T> success) {
        this.busy = true;
        this.status.setText(I18n.get(message));
        this.updateButtons();
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return work.call();
            }

            @Override
            protected void done() {
                try {
                    success.accept(this.get());
                } catch (Exception e) {
                    Logger.LOGGER.warn("Bedrock world operation failed", e);
                    status.setText(I18n.get("bedrock.worlds.failed"));
                } finally {
                    busy = false;
                    updateButtons();
                }
            }
        }.execute();
    }
}
