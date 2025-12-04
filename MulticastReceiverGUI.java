package multicast;

import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import javax.imageio.ImageIO;

public class MulticastReceiverGUI extends JFrame {

    private JPanel chatPanel;
    private JScrollPane scrollPane;
    private final String groupAddress = "230.0.0.0";// adresse multicast
    private final int port = 4446;// port multicast

    private static class FilePart {
        String name;
        int totalParts;
        Map<Integer, byte[]> parts = new TreeMap<>();
    }

    private Map<String, FilePart> inProgress = new HashMap<>();

    public MulticastReceiverGUI() {
        setTitle(" Recepteur Multicast - Style Messenger");
        setSize(800, 600);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        chatPanel = new JPanel();
        chatPanel.setLayout(new BoxLayout(chatPanel, BoxLayout.Y_AXIS));
        scrollPane = new JScrollPane(chatPanel);
        add(scrollPane, BorderLayout.CENTER);

        new Thread(this::receiveMessages).start();// demarrer la reception des messages
            // dans un thread separe
            // pour ne pas bloquer l interface utilisateur
            // lors de la reception des messages
            // et le traitement des paquets
    }

    private void receiveMessages() {
        // creer le socket multicast et rejoindre le groupe
        try (MulticastSocket socket = new MulticastSocket(port)) {// creer le socket multicast
            // rejoindre le groupe multicast
            InetAddress group = InetAddress.getByName(groupAddress);// rejoindre le groupe multicast 
            socket.joinGroup(group);// rejoindre le groupe multicast
            // afficher message de connexion
            // dans l interface utilisateur
            // en utilisant la methode addMessage

            addMessage(" Rejoint le groupe " + groupAddress + ":" + port, null, null, false);

            while (true) {
                byte[] buf = new byte[65535];
                DatagramPacket packet = new DatagramPacket(buf, buf.length);// preparer le paquet pour la reception
                // recevoir le paquet

                socket.receive(packet);
                processPacket(packet);// traiter le paquet recu
                // en utilisant la methode processPacket
            }
        } catch (Exception e) {
            addMessage("Erreur: " + e.getMessage(), null, null, false);
        }
    }

    private void processPacket(DatagramPacket packet) { // traiter le paquet recu
        // Extraire les donnees du paquet
        // Analyser le type de message
        // Reconstituer les fichiers si necessaire
        try {
            byte[] raw = Arrays.copyOfRange(packet.getData(), packet.getOffset(), packet.getOffset() + packet.getLength());

            // Lire uniquement len-tête jusquau premier : apres FILE
            String headerStr = new String(raw, 0, Math.min(200, raw.length), "UTF-8");
            if (headerStr.startsWith("TEXT:")) {
                addMessage(headerStr.substring(5), null, null, false);
                return;
            }
            if (!headerStr.startsWith("FILE:")) return;

            int idStart = 5;
            int idEnd = headerStr.indexOf(:, idStart);
            int nameEnd = headerStr.indexOf(:, idEnd + 1);
            int partInfoEnd = headerStr.indexOf(:, nameEnd + 1);

            String fileId = headerStr.substring(idStart, idEnd);
            String filename = headerStr.substring(idEnd + 1, nameEnd);
            String[] partInfo = headerStr.substring(nameEnd + 1, partInfoEnd).split("/");
            int partNum = Integer.parseInt(partInfo[0]);
            int totalParts = Integer.parseInt(partInfo[1]);

            byte[] fileData = Arrays.copyOfRange(raw, partInfoEnd + 1, raw.length);

            FilePart fp = inProgress.computeIfAbsent(fileId, k -> {
                FilePart f = new FilePart();
                f.name = filename;
                f.totalParts = totalParts;
                return f;
            });

            fp.parts.put(partNum, fileData);

            if (fp.parts.size() == totalParts) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                for (int i = 0; i < totalParts; i++) {
                    baos.write(fp.parts.get(i));
                }
                byte[] fullFile = baos.toByteArray();
                inProgress.remove(fileId);
                addMessage(null, fullFile, filename, false);
            }

        } catch (Exception e) {
            addMessage("Erreur paquet: " + e.getMessage(), null, null, false);
        }
    }

    private void addMessage(String text, byte[] fileData, String fileName, boolean isLocal) {
        JPanel messagePanel = new JPanel();
        messagePanel.setLayout(new BoxLayout(messagePanel, BoxLayout.Y_AXIS));
        messagePanel.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        messagePanel.setBackground(isLocal ? new Color(200, 255, 200) : new Color(240, 240, 240));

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
                        messagePanel.add(new JLabel(" Impossible d afficher l image."));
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
                scrollPane.getVerticalScrollBar().setValue(scrollPane.getVerticalScrollBar().getMaximum())
        );
    }

    private void openTempFile(byte[] data, String filename) {
        try {
            File temp = File.createTempFile("chat_", "_" + filename);
            Files.write(temp.toPath(), data);// ecrire les donnees dans le fichier temporaire
            
            Desktop.getDesktop().open(temp);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Impossible d ouvrir le fichier : " + e.getMessage());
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
            JOptionPane.showMessageDialog(this, "Impossible d enregistrer le fichier : " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MulticastReceiverGUI().setVisible(true));
    }
}
