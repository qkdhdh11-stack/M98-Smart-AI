package io.github.qkdhdh11stack.m98smartai;

/** Fixed emergency travel cards remain usable before downloading a translation pack. */
final class TravelPhrases {
    static final String[] KO={"도와주세요.","화장실이 어디예요?","물 한 잔 주세요.","얼마예요?","카드로 결제할 수 있나요?","천천히 말씀해 주세요.","와이파이가 있나요?","감사합니다."};
    static String[] forCode(String language){
        switch(language){
            case "en":return new String[]{"Please help me.","Where is the restroom?","A glass of water, please.","How much is it?","Can I pay by card?","Please speak slowly.","Is there Wi-Fi?","Thank you."};
            case "ja":return new String[]{"助けてください。","お手洗いはどこですか？","お水を一杯ください。","いくらですか？","カードで支払えますか？","ゆっくり話してください。","Wi-Fiはありますか？","ありがとうございます。"};
            case "zh":return new String[]{"请帮帮我。","洗手间在哪里？","请给我一杯水。","多少钱？","可以刷卡吗？","请说慢一点。","有无线网络吗？","谢谢！"};
            case "th":return new String[]{"ช่วยด้วยค่ะ","ห้องน้ำอยู่ที่ไหนคะ","ขอน้ำหนึ่งแก้วค่ะ","ราคาเท่าไหร่คะ","จ่ายด้วยบัตรได้ไหมคะ","กรุณาพูดช้า ๆ หน่อยค่ะ","มีไวไฟไหมคะ","ขอบคุณค่ะ"};
            case "vi":return new String[]{"Làm ơn giúp tôi với.","Nhà vệ sinh ở đâu ạ?","Cho tôi một ly nước.","Bao nhiêu tiền ạ?","Tôi có thể trả bằng thẻ không?","Xin hãy nói chậm lại.","Ở đây có Wi-Fi không?","Cảm ơn bạn."};
            case "fil":return new String[]{"Tulungan nʼyo po ako.","Nasaan po ang banyo?","Pahingi po ng isang basong tubig.","Magkano po ito?","Puwede po bang magbayad gamit ang card?","Pakibagalan po ang pagsasalita.","May Wi-Fi po ba rito?","Salamat po."};
            case "id":return new String[]{"Tolong bantu saya.","Di mana toilet?","Tolong beri saya segelas air.","Berapa harganya?","Bisa bayar pakai kartu?","Tolong bicara pelan-pelan.","Apakah ada Wi-Fi?","Terima kasih."};
            case "es":return new String[]{"Ayúdeme, por favor.","¿Dónde está el baño?","Un vaso de agua, por favor.","¿Cuánto cuesta?","¿Puedo pagar con tarjeta?","Hable más despacio, por favor.","¿Hay wifi?","Gracias."};
            case "fr":return new String[]{"Aidez-moi, s’il vous plaît.","Où sont les toilettes ?","Un verre d’eau, s’il vous plaît.","Combien ça coûte ?","Puis-je payer par carte ?","Parlez plus lentement, s’il vous plaît.","Y a-t-il du Wi-Fi ?","Merci."};
            case "de":return new String[]{"Bitte helfen Sie mir.","Wo ist die Toilette?","Ein Glas Wasser, bitte.","Wie viel kostet das?","Kann ich mit Karte bezahlen?","Bitte sprechen Sie langsamer.","Gibt es WLAN?","Danke."};
            case "it":return new String[]{"Mi aiuti, per favore.","Dov’è il bagno?","Un bicchiere d’acqua, per favore.","Quanto costa?","Posso pagare con la carta?","Parli più lentamente, per favore.","C’è il Wi-Fi?","Grazie."};
            case "pt":return new String[]{"Ajude-me, por favor.","Onde fica a casa de banho?","Um copo de água, por favor.","Quanto custa?","Posso pagar com cartão?","Fale mais devagar, por favor.","Há Wi-Fi?","Obrigada."};
            default:return null;
        }
    }
    // Whole utterances only. A changed number, negation or extra clause
    // must go through the normal translator, never a partial card match.
    static String quickChinese(String input) {
        if(input==null)return null;
        String s=input.replaceAll("[\\s\\p{Zs}]+","").replaceFirst("[.?!。！？]+$","");
        // Only whole orders: leave extra ingredients and changed spice levels to the translator.
        if(s.matches("고수[는를]?빼(고요?|주시고)[,，、]?(안맵게|맵지않게)해주세요")
                || s.matches("(맵지않게|안맵게)해주시고[,，、]?고수[는를]?빼주세요"))
            return "请不要放香菜，麻烦做成不辣的。";
        if(s.matches("고수[는를]?(빼주세요|넣지말아주세요|넣지마세요)"))
            return "请不要放香菜。";
        if(s.matches("(안맵게|맵지않게)해주세요"))return "麻烦做成不辣的。";
        switch(s){
            case "웨이하이공항으로가주세요":
            case "웨이하이공항까지가주세요":
                return "请送我去威海机场。";
            case "공항까지택시요금이얼마인가요": return "打车到机场要多少钱？";
            case "물한병주세요": case "물1병주세요": return "请给我一瓶水。";
            case "물두병주세요": case "물2병주세요": return "请给我两瓶水。";
            case "물세병주세요": case "물3병주세요": return "请给我三瓶水。";
            case "물네병주세요": case "물4병주세요": return "请给我四瓶水。";
            default:
                return s.matches("[가-힣]+") ? find(s,"ko","zh") : null;
        }
    }

    static String find(String input,String from,String to){
        boolean korean="ko".equals(from);
        if(!korean && !"ko".equals(to))return null;
        String[] lines=forCode(korean?to:from);
        if(lines==null)return null;
        String normalized=key(input);
        for(int i=0;i<KO.length;i++)if(normalized.equals(key(korean?KO[i]:lines[i])))return korean?lines[i]:KO[i];
        return null;
    }
    private static String key(String s){return s.toLowerCase(java.util.Locale.ROOT).replaceAll("[\\s\\p{P}]+","");}
    private TravelPhrases(){}
}
