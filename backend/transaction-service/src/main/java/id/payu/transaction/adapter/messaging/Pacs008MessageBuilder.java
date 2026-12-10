package id.payu.transaction.adapter.messaging;

import id.payu.transaction.adapter.persistence.entity.TransactionEntity;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.StringWriter;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Builds pacs.008 (FIToFICstmrCdtTrf) XML from a reserved interbank transaction.
 * Reference = existing referenceNumber (UETR role) — no new DB column.
 */
@Component
public class Pacs008MessageBuilder {

    private static final String NS = "urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08";
    private static final DateTimeFormatter TS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);

    public String build(TransactionEntity tx) {
        try {
            Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
            var root = doc.createElementNS(NS, "Document");
            root.setAttribute("xmlns", NS);
            doc.appendChild(root);
            var cstmrCdtTrfInitiation = el(doc, root, "CstmrCdtTrfInitiation");
            var grpHdr = el(doc, cstmrCdtTrfInitiation, "GrpHdr");
            el(doc, grpHdr, "MsgId", tx.getReferenceNumber());
            el(doc, grpHdr, "CreDtTm", TS.format(Instant.now()));
            el(doc, grpHdr, "NbOfTxs", "1");
            var pmtInf = el(doc, cstmrCdtTrfInitiation, "PmtInf");
            el(doc, pmtInf, "PmtInfId", tx.getReferenceNumber());
            el(doc, pmtInf, "PmtMtd", "TRF");
            var cdtTrfTxInf = el(doc, pmtInf, "CdtTrfTxInf");
            var ids = el(doc, cdtTrfTxInf, "PmtId");
            el(doc, ids, "InstrId", tx.getReferenceNumber());
            el(doc, ids, "EndToEndId", tx.getReferenceNumber());
            el(doc, ids, "UETR", tx.getReferenceNumber());
            var amt = el(doc, cdtTrfTxInf, "IntrBkSttlmAmt");
            amt.setAttribute("Ccy", tx.getAmount().getCurrency().getCurrencyCode());
            amt.setTextContent(tx.getAmount().getAmount().toPlainString());
            var cdtrAcct = el(doc, cdtTrfTxInf, "CdtrAcct");
            var id = el(doc, cdtrAcct, "Id");
            var othr = el(doc, id, "Othr");
            el(doc, othr, "Id", tx.getRecipientAccountId() != null
                    ? tx.getRecipientAccountId().toString() : tx.getReferenceNumber());
            el(doc, cdtTrfTxInf, "RmtInf", tx.getReferenceNumber());
            var writer = TransformerFactory.newInstance().newTransformer();
            writer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            var out = new StringWriter();
            writer.transform(new DOMSource(doc), new StreamResult(out));
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to build pacs.008 for " + tx.getReferenceNumber(), e);
        }
    }

    private static org.w3c.dom.Element el(Document doc, org.w3c.dom.Element parent, String name) {
        var e = doc.createElementNS(NS, name);
        parent.appendChild(e);
        return e;
    }

    private static org.w3c.dom.Element el(Document doc, org.w3c.dom.Element parent, String name, String text) {
        var e = el(doc, parent, name);
        e.setTextContent(text);
        return e;
    }
}
