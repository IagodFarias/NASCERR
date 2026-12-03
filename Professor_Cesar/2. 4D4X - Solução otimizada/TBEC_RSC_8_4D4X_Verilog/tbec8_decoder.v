// Combinational decoder. Corrects DATA only; does not repair stored redundancy.
// Variant 2/3: NO syndrome lookup table; three region hypotheses.
module tbec8_v2_decoder (
    input  wire [15:0] received_i,
    output wire [7:0]  corrected_data_o,
    output wire [7:0]  syndrome_o,
    output wire [7:0]  data_error_mask_o,
    output wire [2:0]  region_o,
    output wire [1:0]  status_o
);
    // region: 0=NONE, 1=R1, 2=R2, 3=R3, 4=REDUNDANCY, 5=UNKNOWN.
    // status: 0=NO_SYNDROME, 1=DATA_CORRECTED,
    //         2=REDUNDANCY_ONLY, 3=UNCLASSIFIED.
    localparam [2:0] REGION_NONE = 3'd0,
                     REGION_R1 = 3'd1,
                     REGION_R2 = 3'd2,
                     REGION_R3 = 3'd3,
                     REGION_RED = 3'd4,
                     REGION_UNKNOWN = 3'd5;
    localparam [1:0] STATUS_NONE = 2'd0,
                     STATUS_CORRECTED = 2'd1,
                     STATUS_RED = 2'd2,
                     STATUS_UNKNOWN = 2'd3;
    wire [7:0] data_rx = received_i[15:8];
    wire [7:0] check_rx = received_i[7:0];
    wire [7:0] expected_check;
    assign expected_check[7] = data_rx[7] ^ data_rx[4] ^ data_rx[3];
    assign expected_check[6] = data_rx[5] ^ data_rx[6] ^ data_rx[1];
    assign expected_check[5] = data_rx[3] ^ data_rx[0] ^ data_rx[6];
    assign expected_check[4] = data_rx[1] ^ data_rx[2] ^ data_rx[4];
    assign expected_check[3] = data_rx[7] ^ data_rx[3];
    assign expected_check[2] = data_rx[5] ^ data_rx[1];
    assign expected_check[1] = data_rx[6] ^ data_rx[2];
    assign expected_check[0] = data_rx[4] ^ data_rx[0];
    assign syndrome_o = check_rx ^ expected_check;
    wire [3:0] sx = syndrome_o[3:0];

    // The position of the X syndrome components determines candidate data masks.
    wire [7:0] mask_r1 = {sx[3], sx[1], sx[2], sx[0], 4'b0000};
    wire [7:0] mask_r2 = {4'b0000, sx[3], sx[1], sx[2], sx[0]};
    wire [7:0] mask_r3 = {2'b00, sx[2], sx[0], sx[3], sx[1], 2'b00};

    // H=[Q|I]. If only redundancy is corrupted, syndrome IS its error mask.
    // Detect a nonzero error mask wholly inside a 3-position physical window.
    function fits_burst3;
        input [15:0] error_mask;
        reg [15:0] lowest_one;
        reg [15:0] window3;
        begin
            lowest_one = error_mask & (~error_mask + 16'h0001);
            window3 = lowest_one | (lowest_one << 1) | (lowest_one << 2);
            fits_burst3 = (error_mask != 16'h0000) &&
                          ((error_mask & ~window3) == 16'h0000);
        end
    endfunction

    // Parity contribution for candidate data-mask; 4 MSBs of f(data_mask).
    function [3:0] upper_check;
        input [7:0] data_mask;
        begin
            upper_check[3] = data_mask[7] ^ data_mask[4] ^ data_mask[3];
            upper_check[2] = data_mask[5] ^ data_mask[6] ^ data_mask[1];
            upper_check[1] = data_mask[3] ^ data_mask[0] ^ data_mask[6];
            upper_check[0] = data_mask[1] ^ data_mask[2] ^ data_mask[4];
        end
    endfunction

    wire [3:0] residual1 = syndrome_o[7:4] ^ upper_check(mask_r1);
    wire [3:0] residual2 = syndrome_o[7:4] ^ upper_check(mask_r2);
    wire [3:0] residual3 = syndrome_o[7:4] ^ upper_check(mask_r3);
    wire [15:0] hypothesis1 = {mask_r1, residual1, 4'b0000};
    wire [15:0] hypothesis2 = {mask_r2, residual2, 4'b0000};
    wire [15:0] hypothesis3 = {mask_r3, residual3, 4'b0000};
    wire redundancy_only = fits_burst3({8'h00, syndrome_o});
    wire valid_r1 = (mask_r1 != 8'h00) && fits_burst3(hypothesis1);
    wire valid_r2 = (mask_r2 != 8'h00) && fits_burst3(hypothesis2);
    wire valid_r3 = (mask_r3 != 8'h00) && fits_burst3(hypothesis3);

    // Exactly the Java priority: zero > redundancy > R1 > R2 > R3 > unknown.
    reg [7:0] selected_data_mask;
    reg [2:0] selected_region;
    reg [1:0] selected_status;
    always @* begin
        selected_data_mask = 8'h00;
        selected_region = REGION_UNKNOWN;
        selected_status = STATUS_UNKNOWN;
        if (syndrome_o == 8'h00) begin
            selected_region = REGION_NONE;
            selected_status = STATUS_NONE;
        end else if (redundancy_only) begin
            selected_region = REGION_RED;
            selected_status = STATUS_RED;
        end else if (valid_r1) begin
            selected_data_mask = mask_r1;
            selected_region = REGION_R1;
            selected_status = STATUS_CORRECTED;
        end else if (valid_r2) begin
            selected_data_mask = mask_r2;
            selected_region = REGION_R2;
            selected_status = STATUS_CORRECTED;
        end else if (valid_r3) begin
            selected_data_mask = mask_r3;
            selected_region = REGION_R3;
            selected_status = STATUS_CORRECTED;
        end
    end

    assign corrected_data_o = data_rx ^ selected_data_mask;
    assign data_error_mask_o = selected_data_mask;
    assign region_o = selected_region;
    assign status_o = selected_status;
endmodule
