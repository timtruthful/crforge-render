# crv-3dbarrel checkpoint notes (paused 2026-12-02)
- 3d-props trace: BarbLog ability tapped (given tick 225); end 1080 (match ends 1082). Barbarian: Skill 246, Custom1 roll 253 (ReRolling projectile, no FileName/ExportName: invisible + TrailEffect), Custom2 269, then _Origin (barrel off) from 290. Scenes in v1/renderProps3d.
- Naked row: crforge refuses a deflected reroll (BarbReRollRun "deflected ... not modelled") -> fork-ask issue to file.
- #233 projectile state: FUN_009545e0 builds the 3D visual via FUN_00e16d60 with struct {wrapper, ctl, +0x10 = 0 (local_b0), -1}; FUN_00e13bb0 sets visual +0x68 = FUN_00e139d0(wrapper+0x98 map, 0) -> FUN_008ab488 int->int hash lookup, default map[10]. Believed: map = AnimState remapping slot->state index, slot 0 = "Walk" in remap; so a projectile plays Walk (else default). Still to confirm: who fills wrapper+0x98's map (character path: FUN_00935fd0 -> FUN_0094a310 with param_7 +0x10 = slot).
- Projectile update FUN_009554b0: +0xe0 angle (int)(heading+90), +0xb8 frame = (travelled/speed*50)/(+0x188 *1000) mod +0x110 (FUN_00e149d4 = frame count from FUN_00e136a0 on state +0x68).
- Not yet done: #238 (Balloon joint hides, Musketeer turret aiming IK, broken tomb converter); findings/provenance/parity rows; fork-ask fm: issue for the deflected reroll; rebase onto the new main.
- Scratch outside the repo: Ghidra query copy at /home/user/firstmate/data/crv-3dbarrel/gq (run q.sh from a cwd other than gq/), render scenes at /home/user/firstmate/data/crv-3dbarrel/v1/renderProps3d.
- Drop this file before the PR.
