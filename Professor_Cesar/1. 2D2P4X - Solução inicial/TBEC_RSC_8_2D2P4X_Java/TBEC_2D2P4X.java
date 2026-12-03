/**
 * TBEC-RSC-8 (2D+2P+4X)
 * *
 * Palavra fisica, da esquerda para a direita, posicoes 1..16:
 * A1 B1 A2 B2 A3 B3 A4 B4 | D1 D2 P1 P2 | XA13 XA24 XB13 XB24.
 *
 * Garantia testada: recuperar os dados para UM burst de comprimento <= 3,
 * incluindo o padrao 101, em qualquer parte da palavra fisica.
 * Nao classifica arbitrariamente erros com comprimento > 3.
 */
public final class TBEC_2D2P4X {
    public enum Region { R1, R2, R3, ONLY_REDUNDANCY, NONE, UNKNOWN }
    public static final class Result {
        public final int receivedWord, correctedData, syndrome, errorMask;
        public final Region region;
        Result(int w, int d, int s, int e, Region r) {
            receivedWord=w; correctedData=d; syndrome=s; errorMask=e; region=r;
        }
        @Override public String toString() {
            return "recebido="+bits(receivedWord,16)+"  sindrome="+bits(syndrome,8)
                    +"  regiao="+region+"  corrigido="+bits(correctedData,8)
                    +"  mascara="+bits(errorMask,16);
        }
    }
    private TBEC_2D2P4X() {}

    public static String bits(int n, int size) {
        StringBuilder sb=new StringBuilder();
        for(int i=size-1;i>=0;i--) sb.append(((n>>>i)&1));
        return sb.toString();
    }
    /** D1=A2^A3^B4, 
     *  D2=A1^A2^B2^A4,
     *  P1=A1^B1^A2^B2, 
     *  P2=A3^B3^A4^B4.
     **/
    public static int redundancy(int d) {
        if(d<0||d>255) 
        	throw new IllegalArgumentException("Data must have 8 bits");
        int a1=(d>>>7)&1, b1=(d>>>6)&1, a2=(d>>>5)&1, b2=(d>>>4)&1;
        int a3=(d>>>3)&1, b3=(d>>>2)&1, a4=(d>>>1)&1, b4=d&1;
        int d1=a2^a3^b4;
        int d2=a1^a2^b2^a4;
        int p1=a1^b1^a2^b2;
        int p2=a3^b3^a4^b4;
        int xa13=a1^a3,xa24=a2^a4,xb13=b1^b3,xb24=b2^b4;
        return (d1<<7)|(d2<<6)|(p1<<5)|(p2<<4)|(xa13<<3)|(xa24<<2)|(xb13<<1)|xb24;
    }
    public static int encode(int d){return (d<<8)|redundancy(d);}
    public static int syndrome(int w){return (w&255)^redundancy((w>>>8)&255);}

    /** Tests if all erroneous positions are contained within at most 3 successive bits. */
    private static boolean fitsBurst3(int mask){
        if(mask<=0 || (mask & ~0xFFFF)!=0)return false;
        int b = mask & -mask;
        return (mask & ~(b|(b<<1)|(b<<2)))==0;
    }
    private static int maskFromX(int sx, Region region){
        int a13=(sx>>>3)&1,a24=(sx>>>2)&1,b13=(sx>>>1)&1,b24=sx&1;
        switch(region){
            case R1: return (a13<<7)|(b13<<6)|(a24<<5)|(b24<<4);
            case R2: return (a13<<3)|(b13<<2)|(a24<<1)|b24;
            case R3: return (a24<<5)|(b24<<4)|(a13<<3)|(b13<<2);
            default:throw new IllegalArgumentException("Not a data region");
        }
    }
 
    public static Result decode(int word){
        if(word<0 || word>0xFFFF)
        	throw new IllegalArgumentException("Word must have 16 bits");
        int s=syndrome(word), receivedData=(word>>>8)&255;
        if(s==0)
        	return new Result(word,receivedData,s,0,Region.NONE);
        // H=[Q | I8], hence an error confined to redundancy produces s=e_red.
        if(fitsBurst3(s))
        	return new Result(word,receivedData,s,s,Region.ONLY_REDUNDANCY);
        int sx=s&0x0f, sDP=s>>>4;
        for(Region r: new Region[]{Region.R1,Region.R2,Region.R3}){
            int dataMask=maskFromX(sx,r);
            if(dataMask==0)continue;
            int residualDP=sDP^(redundancy(dataMask)>>>4);
            int fullMask=(dataMask<<8)|(residualDP<<4);
            if(fitsBurst3(fullMask))
                return new Result(word,receivedData^dataMask,s,fullMask,r);
        }
        return new Result(word,receivedData,s,0,Region.UNKNOWN);
    }
}
