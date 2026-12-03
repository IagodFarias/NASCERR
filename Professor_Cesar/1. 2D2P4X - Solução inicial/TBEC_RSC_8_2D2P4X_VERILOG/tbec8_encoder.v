// V3 - Engineering adaptation, not the published (16,32) TBEC-RSC.
// Bit 15 is physical position 1, bit 0 physical position 16.
// data_i = A1 B1 A2 B2 A3 B3 A4 B4 (MSB first).
// redundancy: D1 D2 P1 P2 XA13 XA24 XB13 XB24
module tbec8_encoder (
    input wire [7:0] data_i,
    output wire [15:0] codeword_o
);
    wire [7:0] checks;

    assign checks[7] = data_i[5] ^ data_i[3] ^ data_i[0];
    assign checks[6] = data_i[7] ^ data_i[5] ^ data_i[4] ^ data_i[1];
    assign checks[5] = data_i[7] ^ data_i[6] ^ data_i[5] ^ data_i[4];
    assign checks[4] = data_i[3] ^ data_i[2] ^ data_i[1] ^ data_i[0];
    assign checks[3] = data_i[7] ^ data_i[3];
    assign checks[2] = data_i[5] ^ data_i[1];
    assign checks[1] = data_i[6] ^ data_i[2];
    assign checks[0] = data_i[4] ^ data_i[0];
    assign codeword_o = {data_i, checks};
endmodule
