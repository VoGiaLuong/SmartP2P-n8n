package com.p2p.storage;

import com.p2p.model.FileInfo;
import com.p2p.model.SecurityResult;
import com.p2p.model.TransferSession;
import com.p2p.security.SecurityChecker;
import com.p2p.util.FileUtil;
import com.p2p.webhook.N8nClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;

public class FileOrganizer {
    private static final Logger logger = LogManager.getLogger(FileOrganizer.class);

    private final StorageManager storageManager;
    private final SecurityChecker securityChecker;
    private final N8nClient n8nClient;

    public FileOrganizer(StorageManager storageManager) {
        this.storageManager = storageManager;
        this.securityChecker = new SecurityChecker(storageManager);
        this.n8nClient = new N8nClient();
    }

    /**
     * Process received file: security check, organize (rule-based), and notify n8n (Workflow 2).
     */
    public void processReceivedFile(TransferSession session) {
        if (session.getStatus() != TransferSession.TransferStatus.COMPLETE) {
            logger.warn("Cannot process incomplete transfer session: {}", session.getSessionId());
            return;
        }

        File file = new File(session.getDestinationPath());
        if (!file.exists()) {
            logger.error("Received file does not exist: {}", session.getDestinationPath());
            return;
        }

        try {
            // 1) Security check first (always)
            logger.info("Performing security check on: {}", file.getName());
            SecurityResult securityResult = securityChecker.checkFile(file);

            FileInfo fileInfo = session.getFileInfo();
            if (fileInfo == null) {
                logger.error("FileInfo missing in session: {}", session.getSessionId());
                return;
            }

            // Update FileInfo with MIME type from security result (if available)
            if (securityResult.getActualMime() != null && !securityResult.getActualMime().isEmpty()) {
                fileInfo.setMimeType(securityResult.getActualMime());
            }

            // If quarantined -> notify automation (Workflow 2) but DO NOT organize further
            if (securityResult.isQuarantined()) {
                logger.warn("File quarantined: {}", file.getName());
                n8nClient.sendWebhook(file, fileInfo, securityResult, file.getAbsolutePath(), null);
                return;
            }

            // 2) Organize file (rule-based: MIME/extension)
            //    Option B: AI runs inside n8n Workflow 2, not in Java core.
            File finalFile = file;
            if (securityResult.isSafe()) {
                finalFile = organizeFile(finalFile, fileInfo);
            } else {
                logger.warn("File failed security check (not quarantined but not safe): {}", file.getName());
            }

            // Update session destination path if moved
            if (finalFile != null && finalFile.exists()) {
                session.setDestinationPath(finalFile.getAbsolutePath());
            }

            // 3) Notify N8n automation (Workflow 2 will run AI + Gmail/Sheets/Calendar)
            if (finalFile != null && finalFile.exists()) {
                n8nClient.sendWebhook(finalFile, fileInfo, securityResult, finalFile.getAbsolutePath(), null);
            } else {
                n8nClient.sendWebhook(file, fileInfo, securityResult, file.getAbsolutePath(), null);
            }

        } catch (Exception e) {
            logger.error("Error processing received file: {}", file.getName(), e);
        }
    }

    /**
     * Organize file into appropriate directory (rule-based)
     */
    private File organizeFile(File file, FileInfo fileInfo) throws IOException {
        String category = FileUtil.getFileNameWithoutExtension(fileInfo.getFileName());
        String targetDir = storageManager.getOrganizedSubdirectory(category);
        String targetPath = targetDir + File.separator + file.getName();
        File targetFile = new File(targetPath);
        int counter = 1;
        while (targetFile.exists()) {
            String newName = FileUtil.addSuffixToFilename(file.getName(), "_" + counter);
            targetFile = new File(targetDir + File.separator + newName);
            counter++;
        }

        FileUtil.moveFile(file, targetFile);
        logger.info("Organized file to: {} (category={})", targetFile.getAbsolutePath(), category);
        return targetFile;
    }


    @SuppressWarnings("unused")
    private void notifyN8n(File file, FileInfo fileInfo, SecurityResult securityResult) {
        try {
            n8nClient.sendWebhook(file, fileInfo, securityResult, file.getAbsolutePath(), null);
        } catch (Exception e) {
            logger.warn("Cannot notify n8n: {}", e.getMessage());
        }
    }
}
