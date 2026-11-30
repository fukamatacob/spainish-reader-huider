# Individual desktop-to-Android differences

Every difference is listed; no aggregate substitution.

## A

### GEN-0023

- `mt` mismatch
- Android: status=`OK`, span=`{'end': 71, 'start': 68, 'surface': 'had'}`, primary=`had`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 71, 'start': 68, 'surface': 'had'}`, primary=`had`, reason=`None`

### GEN-0045

- `functional` mismatch
- Android: status=`OK`, span=`{'end': 24, 'start': 18, 'surface': 'sought'}`, primary=`sought`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 24, 'start': 12, 'surface': 'being sought'}`, primary=`being sought`, reason=`None`

### GEN-0069

- `functional` mismatch
- `mt` mismatch
- Android: status=`OK`, span=`{'end': 66, 'start': 51, 'surface': 'you will get it'}`, primary=`you will get it`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 70, 'start': 55, 'surface': 'you will get it'}`, primary=`you will get it`, reason=`None`

## B-INT8

### GEN-0012

- `pairs` mismatch
- Android: status=`ABSTAIN`, span=`None`, primary=`None`, reason=`NO_ALIGNED_TARGET_TOKEN`
- Desktop: status=`ABSTAIN`, span=`None`, primary=`None`, reason=`NO_ALIGNED_TARGET_TOKEN`

### GEN-0023

- `mt` mismatch
- Android: status=`OK`, span=`{'end': 71, 'start': 68, 'surface': 'had'}`, primary=`had`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 71, 'start': 68, 'surface': 'had'}`, primary=`had`, reason=`None`

### GEN-0028

- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 90, 'start': 83, 'surface': 'created'}`, primary=`created`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 90, 'start': 83, 'surface': 'created'}`, primary=`created`, reason=`None`

### GEN-0030

- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 32, 'start': 24, 'surface': 'declared'}`, primary=`declared`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 32, 'start': 24, 'surface': 'declared'}`, primary=`declared`, reason=`None`

### GEN-0050

- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 84, 'start': 75, 'surface': 'delighted'}`, primary=`delighted`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 84, 'start': 75, 'surface': 'delighted'}`, primary=`delighted`, reason=`None`

### GEN-0056

- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 36, 'start': 29, 'surface': 'recover'}`, primary=`recover`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 36, 'start': 29, 'surface': 'recover'}`, primary=`recover`, reason=`None`

### GEN-0069

- `functional` mismatch
- `mt` mismatch
- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 66, 'start': 64, 'surface': 'it'}`, primary=`it`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 70, 'start': 68, 'surface': 'it'}`, primary=`it`, reason=`None`

### GEN-0076

- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 116, 'start': 113, 'surface': 'and'}`, primary=`and`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 116, 'start': 113, 'surface': 'and'}`, primary=`and`, reason=`None`

### GEN-0097

- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 5, 'start': 0, 'surface': 'Today'}`, primary=`Today`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 5, 'start': 0, 'surface': 'Today'}`, primary=`Today`, reason=`None`

### GEN-0119

- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 38, 'start': 36, 'surface': 'to'}`, primary=`to`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 38, 'start': 36, 'surface': 'to'}`, primary=`to`, reason=`None`

## B-FP32

### GEN-0023

- `mt` mismatch
- Android: status=`OK`, span=`{'end': 71, 'start': 68, 'surface': 'had'}`, primary=`had`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 71, 'start': 68, 'surface': 'had'}`, primary=`had`, reason=`None`

### GEN-0069

- `functional` mismatch
- `mt` mismatch
- `pairs` mismatch
- Android: status=`OK`, span=`{'end': 66, 'start': 64, 'surface': 'it'}`, primary=`it`, reason=`None`
- Desktop: status=`OK`, span=`{'end': 70, 'start': 68, 'surface': 'it'}`, primary=`it`, reason=`None`

## Raw pair differences (B configurations)

### B-INT8

- `GEN-0012`: Android pairs=26, desktop pairs=26, status Android=ABSTAIN, desktop=ABSTAIN
- `GEN-0028`: Android pairs=20, desktop pairs=19, status Android=OK, desktop=OK
- `GEN-0030`: Android pairs=21, desktop pairs=21, status Android=OK, desktop=OK
- `GEN-0050`: Android pairs=23, desktop pairs=24, status Android=OK, desktop=OK
- `GEN-0056`: Android pairs=11, desktop pairs=10, status Android=OK, desktop=OK
- `GEN-0069`: Android pairs=13, desktop pairs=14, status Android=OK, desktop=OK
- `GEN-0076`: Android pairs=29, desktop pairs=29, status Android=OK, desktop=OK
- `GEN-0097`: Android pairs=25, desktop pairs=25, status Android=OK, desktop=OK
- `GEN-0119`: Android pairs=25, desktop pairs=25, status Android=OK, desktop=OK

### B-FP32

- `GEN-0069`: Android pairs=13, desktop pairs=14, status Android=OK, desktop=OK

## Android pairwise differences

### A vs B-FP32

Prediction differences: 36; span differences: 36; abstention differences: 12.

Cases: GEN-0003, GEN-0007, GEN-0008, GEN-0009, GEN-0010, GEN-0012, GEN-0015, GEN-0017, GEN-0019, GEN-0025, GEN-0026, GEN-0027, GEN-0029, GEN-0036, GEN-0039, GEN-0044, GEN-0051, GEN-0054, GEN-0055, GEN-0059, GEN-0060, GEN-0063, GEN-0064, GEN-0066, GEN-0067, GEN-0068, GEN-0069, GEN-0072, GEN-0074, GEN-0075, GEN-0077, GEN-0079, GEN-0087, GEN-0097, GEN-0119, SYN-004

### A vs B-INT8

Prediction differences: 35; span differences: 35; abstention differences: 11.

Cases: GEN-0003, GEN-0007, GEN-0008, GEN-0009, GEN-0010, GEN-0012, GEN-0015, GEN-0017, GEN-0025, GEN-0026, GEN-0027, GEN-0029, GEN-0036, GEN-0039, GEN-0044, GEN-0051, GEN-0054, GEN-0055, GEN-0059, GEN-0060, GEN-0063, GEN-0064, GEN-0066, GEN-0067, GEN-0068, GEN-0069, GEN-0072, GEN-0074, GEN-0075, GEN-0077, GEN-0079, GEN-0087, GEN-0097, GEN-0119, SYN-004

### B-INT8 vs B-FP32

Prediction differences: 1; span differences: 1; abstention differences: 1.

Cases: GEN-0019

