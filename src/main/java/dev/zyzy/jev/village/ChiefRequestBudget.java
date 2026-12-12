package dev.zyzy.jev.village;

/** Initial chief allowance. Zero means unlimited; a restored run keeps its own saved allowance. */
public final class ChiefRequestBudget {
    public static final int DEFAULT=0;
    public static final int MAX=512;
    private ChiefRequestBudget() { }

    public static int parse(String raw) {
        if(raw==null||raw.isBlank())return DEFAULT;
        String configured=raw.trim();
        if(configured.equalsIgnoreCase("unlimited"))return 0;
        try {int value=Integer.parseInt(configured);return value==0?0:Math.max(1,Math.min(MAX,value));}
        catch(NumberFormatException invalid){return 1;}
    }

    /** Includes reservations not yet acknowledged by the ledger; unlimited is not a finite allowance. */
    public static int remaining(int savedBudget,int reserved) {
        if(savedBudget<0||reserved<0)throw new IllegalArgumentException("chief-invalid-budget-state");
        return savedBudget==0?Integer.MAX_VALUE-1:Math.max(0,savedBudget-reserved);
    }
}
