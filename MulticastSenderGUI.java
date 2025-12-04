package multicast;

import javax.swing.*;//pour creer l’interface graphique
import java.awt.*;//pour les composants graphiques et les interactions (clic souris, layout…).
import java.io.*;//pour lire/ecrire des fichiers et flux reseau
import java.net.*;//pour creer le socket TCP./Fournit les classes pour la communication reseau.
import java.nio.file.Files;//pour manipuler facilement les fichiers sur disque.
import java.util.UUID;
import javax.imageio.ImageIO;

public class MulticastSenderGUI extends JFrame {

    private JPanel chatPanel;
    private JScrollPane scrollPane;
    private JTextField messageField;
    private JButton sendButton, sendFileButton;

    private final String groupAddress = "230.0.0.0";
    private final int port = 4446;
    private MulticastSocket socket;
    private InetAddress group;
    private static final int CHUNK_SIZE = 60000;

    public MulticastSenderGUI() {
        setTitle(" Émetteur Multicast - Style Messenger");
        setSize(800, 600);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        chatPanel = new JPanel();
        chatPanel.setLayout(new BoxLayout(chatPanel, BoxLayout.Y_AXIS));
        scrollPane = new JScrollPane(chatPanel);
        add(scrollPane, BorderLayout.CENTER);

        messageField = new JTextField();
        sendButton = new JButton("Envoyer");
        sendFileButton = new JButton(" Fichier/Image");

        JPanel southPanel = new JPanel(new BorderLayout());
        southPanel.add(messageField, BorderLayout.CENTER);
        southPanel.add(sendButton, BorderLayout.EAST);

        add(southPanel, BorderLayout.SOUTH);
        add(sendFileButton, BorderLayout.NORTH);

        try {
            socket = new MulticastSocket();
            group = InetAddress.getByName(groupAddress);
            addMessage("Connecte au groupe " + groupAddress + ":" + port, null, null, true);
        } catch (Exception e) {
            addMessage("Erreur socket: " + e.getMessage(), null, null, true);
        }

        sendButton.addActionListener(e -> sendText());
        messageField.addActionListener(e -> sendText());
        sendFileButton.addActionListener(e -> sendFile());
    }

    private void sendText() {
        String message = messageField.getText().trim();
        if (message.isEmpty()) return;

        try {
            String header = "TEXT:" + message;
            byte[] buf = header.getBytes("UTF-8");
            DatagramPacket packet = new DatagramPacket(buf, buf.length, group, port);
            socket.send(packet);

            addMessage("Moi : " + message, null, null, true);
            messageField.setText("");
        } catch (Exception ex) {
            addMessage("Erreur envoi texte: " + ex.getMessage(), null, null, true);
        }
    }

    private void sendFile() {
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File file = chooser.getSelectedFile();

        try {
            byte[] data = Files.readAllBytes(file.toPath());
            String fileId = UUID.randomUUID().toString();
            int totalParts = (int) Math.ceil((double) data.length / CHUNK_SIZE);

            addMessage(" " + file.getName(), data, file.getName(), true);

            for (int i = 0; i < totalParts; i++) {
                int start = i * CHUNK_SIZE;
                byte[] chunk = new byte[Math.min(CHUNK_SIZE, data.length - start)];
                System.arraycopy(data, start, chunk, 0, chunk.length);

                String header = "FILE:" + fileId + ":" + file.getName() + ":" + i + "/" + totalParts + ":";
                byte[] headerBytes = header.getBytes("UTF-8");

                byte[] full = new byte[headerBytes.length + chunk.length];
                System.arraycopy(headerBytes, 0, full, 0, headerBytes.length);
                System.arraycopy(chunk, 0, full, headerBytes.length, chunk.length);

                socket.send(new DatagramPacket(full, full.length, group, port));
                Thread.sleep(10);
            }

        } catch (Exception ex) {
            addMessage("Erreur envoi fichier: " + ex.getMessage(), null, null, true);
        }
    }

    private void addMessage(String text, byte[] fileData, String fileName, boolean isLocal) {
        JPanel messagePanel = new JPanel();
        messagePanel.setLayout(new BoxLayout(messagePanel, BoxLayout.Y_AXIS));
        messagePanel.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        messagePanel.setBackground(isLocal ? new Color(200, 255, 200) : new Color(230, 230, 230));

        if (fileData != null && fileName != null) {
            boolean isImage = fileName.toLowerCase().matches(".*\\.(jpg|jpeg|png|gif|bmp)$");
            if (isImage) {
                messagePanel.add(new JLabel(fileName + " :"));
                try {
                    InputStream is = new ByteArrayInputStream(fileData);
                    Image img = ImageIO.read(is);
                    if (img != null) {
                        Image scaled = img.getScaledInstance(270, -1, Image.SCALE_SMOOTH);
                        messagePanel.add(new JLabel(new ImageIcon(scaled)));
                    } else {
                        messagePanel.add(new JLabel("⚠ Impossible d’afficher l’image."));
                    }
                } catch (Exception e) {
                    messagePanel.add(new JLabel("Erreur affichage image: " + e.getMessage()));
                }
            } else {
                messagePanel.add(new JLabel(" " + fileName));
                JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
                JButton openBtn = new JButton("Ouvrir");
                JButton saveBtn = new JButton("Telecharger");
                openBtn.addActionListener(e -> openTempFile(fileData, fileName));
                saveBtn.addActionListener(e -> saveFile(fileData, fileName));
                btnPanel.add(openBtn);
                btnPanel.add(saveBtn);
                messagePanel.add(btnPanel);
            }
        }

        if (text != null) messagePanel.add(new JLabel(text));

        JPanel wrapper = new JPanel(new FlowLayout(isLocal ? FlowLayout.RIGHT : FlowLayout.LEFT));
        wrapper.setBackground(Color.WHITE);
        wrapper.add(messagePanel);

        chatPanel.add(wrapper);
        chatPanel.revalidate();
        chatPanel.repaint();

        SwingUtilities.invokeLater(() ->
                scrollPane.getVerticalScrollBar().setValue(
                        scrollPane.getVerticalScrollBar().getMaximum()
                )
        );
    }

    private void openTempFile(byte[] data, String fileName) {
        try {
            File temp = File.createTempFile("chat_", "_" + fileName);
            Files.write(temp.toPath(), data);
            Desktop.getDesktop().open(temp);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Impossible d’ouvrir le fichier : " + e.getMessage());
        }
    }

    private void saveFile(byte[] data, String fileName) {
        try {
            JFileChooser chooser = new JFileChooser();
            chooser.setSelectedFile(new File(fileName));
            if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                Files.write(chooser.getSelectedFile().toPath(), data);
                JOptionPane.showMessageDialog(this, " Fichier enregistre !");
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Impossible d’enregistrer le fichier : " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MulticastSenderGUI().setVisible(true));
    }
}
