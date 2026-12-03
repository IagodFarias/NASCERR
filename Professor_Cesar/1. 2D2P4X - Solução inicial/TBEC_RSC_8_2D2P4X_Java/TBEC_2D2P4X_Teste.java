import java.util.HashSet;
import java.util.EnumMap;
/** Exhaustive test on all 256 information words and every single burst of length 1..3. */
public final class TBEC_2D2P4X_Teste {
    private static int physicalBit(int pos0){
    	return 1 << (15-pos0);
    }
    public static void main(String[] args){
        int[] byLength = new int[4];
        HashSet<Integer> seen = new HashSet<Integer>();
        EnumMap<TBEC_2D2P4X.Region, Integer> regions = new EnumMap<TBEC_2D2P4X.Region, Integer>(TBEC_2D2P4X.Region.class);
        for(int begin=0; begin<16; begin++) {
            for(int len=1;len<=3&&begin+len<=16;len++) {
                int possibilities = len==3 ? 2 : 1;
                for(int inside=0;inside<possibilities;inside++) {
                    int error=physicalBit(begin);
                    if(len>=2)
                    	error|=physicalBit(begin+len-1);
                    if(len==3&&inside==1)
                    	error|=physicalBit(begin+1);
                    int syndrome=TBEC_2D2P4X.syndrome(error);
                    if(!seen.add(syndrome))
                        throw new AssertionError("Colliding burst syndromes for e="+error);
                    for(int data=0;data<256;data++) {
                        int received=TBEC_2D2P4X.encode(data)^error;
                        TBEC_2D2P4X.Result r=TBEC_2D2P4X.decode(received);
                        if(r.correctedData!=data)
                            throw new AssertionError("Failed: d="+data+" e="+error+" "+r);
                        byLength[len]++;
                    }
                    TBEC_2D2P4X.Region region=TBEC_2D2P4X.decode(error).region;
                    regions.put(region,regions.containsKey(region)?regions.get(region)+1:1);
                }
            }
        }
        int zero=0,known=0,unknown=0;
        for(int word=0;word<65536;word++){
            TBEC_2D2P4X.Region r=TBEC_2D2P4X.decode(word).region;
            if(r==TBEC_2D2P4X.Region.NONE)
            	zero++;
            else if(r==TBEC_2D2P4X.Region.UNKNOWN)
            	unknown++;
            else 
            	known++;
        }
        System.out.println("TBEC 2D+2P+4X");
        System.out.println("Unicos 59 syndromes: "+seen.size());
        System.out.println("1-pos: "+byLength[1]+" / 4096");
        System.out.println("2-pos: "+byLength[2]+" / 3840");
        System.out.println("3-pos: "+byLength[3]+" / 7168");
        System.out.println("Total: "+(byLength[1]+byLength[2]+byLength[3])+" / 15104");
        System.out.println("Pattern region counts: "+regions);
        System.out.println("All 65536 received words: zero="+zero+", known="+known+", unknown="+unknown);
        System.out.println("Example d=11100101, 101 burst at positions 3 and 5:");
        int received=TBEC_2D2P4X.encode(0b11100101)^physicalBit(2)^physicalBit(4);
        System.out.println(TBEC_2D2P4X.decode(received));
    }
}
