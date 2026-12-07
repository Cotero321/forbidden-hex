package com.example.akaishi.forbidden.forge.nether;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

final class UpperHostileLayers {
    private UpperHostileLayers() {}

    static ModelPart walker() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4, -2, -2.5F, 8, 11, 5)
                .texOffs(16, 37).addBox(-4.5F, 7, -3, 9, 2, 6)
                .texOffs(0, 46).addBox(-4, 9, -2.5F, 8, 3, 5)
                .texOffs(20, 54).addBox(1, 1, -3, 2, 2, 1)
                .texOffs(0, 28).addBox(-5, -2.4F, -3, 10, 3, 6),
                PartPose.offset(0, 2, 0));
        body.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(26, 0).addBox(-3.5F, -8, -3.5F, 7, 8, 7)
                .texOffs(32, 28).addBox(-3.5F, -8.4F, -3.5F, 7, 2, 7, new CubeDeformation(0.16F))
                .texOffs(16, 16).addBox(-3.5F, -7, -0.5F, 7, 6, 4, new CubeDeformation(0.075F)),
                PartPose.offset(0, -1, -0.4F));
        body.addOrReplaceChild("mantle", CubeListBuilder.create()
                .texOffs(26, 46).addBox(-4.5F, 0, 0, 9, 5, 1)
                .texOffs(54, 0).addBox(-4, 5, 0, 4, 4, 1)
                .texOffs(12, 54).addBox(0, 5, 0, 3, 2, 1),
                PartPose.offsetAndRotation(0, -2, 2.4F, 0.08727F, 0, 0));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(38, 16).addBox(-1.5F, -1, -2, 3, 6, 4)
                .texOffs(46, 46).addBox(-1.5F, 5, -2, 3, 2, 4, new CubeDeformation(0.035F))
                .texOffs(52, 16).addBox(-1.5F, 7, -1.5F, 3, 4, 3)
                .texOffs(0, 54).addBox(-1.5F, 10, -2, 3, 2, 3),
                PartPose.offset(-5, 0, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0, 16).addBox(-2, 0, -2, 4, 8, 4)
                .texOffs(0, 37).addBox(-2, 7, -2, 4, 5, 4, new CubeDeformation(0.06F))
                .texOffs(46, 37).addBox(-2, 10, -3, 4, 2, 4, new CubeDeformation(0.095F)),
                PartPose.offset(-2, 12, 0));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(38, 16).addBox(-1.5F, -1, -2, 3, 6, 4)
                .texOffs(46, 46).addBox(-1.5F, 5, -2, 3, 2, 4, new CubeDeformation(0.035F))
                .texOffs(52, 16).addBox(-1.5F, 7, -1.5F, 3, 4, 3)
                .texOffs(0, 54).addBox(-1.5F, 10, -2, 3, 2, 3),
                PartPose.offset(5, 0, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(0, 16).addBox(-2, 0, -2, 4, 8, 4)
                .texOffs(0, 37).addBox(-2, 7, -2, 4, 5, 4, new CubeDeformation(0.06F))
                .texOffs(46, 37).addBox(-2, 10, -3, 4, 2, 4, new CubeDeformation(0.095F)),
                PartPose.offset(2, 12, 0));
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    static ModelPart skeleton() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-1, -1, 0, 2, 11, 2)
                .texOffs(32, 21).addBox(-4, -1, -1.5F, 8, 2, 3)
                .texOffs(34, 13).addBox(-3.5F, 9, -1.5F, 7, 2, 4)
                .texOffs(40, 0).addBox(-1, 1, -2, 2, 7, 2),
                PartPose.offset(0, 2, 0));
        body.addOrReplaceChild("ribs_0", CubeListBuilder.create()
                .texOffs(32, 27).addBox(-3.5F, 0, -2, 7, 1, 1, new CubeDeformation(0.045F))
                .texOffs(24, 27).addBox(-3.5F, 0, -1, 1, 1, 3)
                .texOffs(24, 27).addBox(2.5F, 0, -1, 1, 1, 3),
                PartPose.offset(0, 1.3F, 0));
        body.addOrReplaceChild("ribs_1", CubeListBuilder.create()
                .texOffs(32, 27).addBox(-3.5F, 0, -2, 7, 1, 1, new CubeDeformation(0.045F))
                .texOffs(24, 27).addBox(-3.5F, 0, -1, 1, 1, 3)
                .texOffs(24, 27).addBox(2.5F, 0, -1, 1, 1, 3),
                PartPose.offset(0, 4, 0));
        body.addOrReplaceChild("ribs_2", CubeListBuilder.create()
                .texOffs(48, 27).addBox(-2.5F, 0, -2, 5, 1, 1, new CubeDeformation(0.045F))
                .texOffs(24, 27).addBox(-2.5F, 0, -1, 1, 1, 3)
                .texOffs(24, 27).addBox(1.5F, 0, -1, 1, 1, 3),
                PartPose.offset(0, 6.7F, 0));
        body.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(8, 0).addBox(-3.5F, -8, -3, 7, 6, 6)
                .texOffs(0, 21).addBox(-2.5F, -2, -3, 5, 2, 4)
                .texOffs(0, 13).addBox(-3.5F, -8.25F, -3, 7, 2, 6, new CubeDeformation(0.14F))
                .texOffs(56, 0).addBox(1.5F, -7, 2, 2, 7, 1, new CubeDeformation(0.07F)),
                PartPose.offset(0, -0.8F, 0));
        body.addOrReplaceChild("sash", CubeListBuilder.create()
                .texOffs(34, 0).addBox(-1, -0.6F, -0.6F, 2, 11, 1),
                PartPose.offsetAndRotation(-1.4F, -0.5F, -2.1F, 0, 0, -0.41888F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(48, 0).addBox(-1, -1, -1, 2, 6, 2)
                .texOffs(0, 27).addBox(-1.5F, 3.8F, -1.5F, 3, 2, 3, new CubeDeformation(0.035F))
                .texOffs(26, 13).addBox(-1, 5.5F, -1, 2, 5, 2)
                .texOffs(54, 21).addBox(-1.5F, 10, -1, 3, 2, 2),
                PartPose.offset(-4.5F, 0.1F, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(40, 0).addBox(-1, 0, -1, 2, 7, 2)
                .texOffs(12, 27).addBox(-1.5F, 5, -1.5F, 3, 2, 3)
                .texOffs(56, 13).addBox(-1, 7, -1, 2, 4, 2)
                .texOffs(18, 21).addBox(-1.5F, 10, -2, 3, 2, 4, new CubeDeformation(0.035F)),
                PartPose.offset(-1.9F, 12, 0));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(48, 0).addBox(-1, -1, -1, 2, 6, 2)
                .texOffs(0, 27).addBox(-1.5F, 3.8F, -1.5F, 3, 2, 3, new CubeDeformation(0.035F))
                .texOffs(26, 13).addBox(-1, 5.5F, -1, 2, 5, 2)
                .texOffs(54, 21).addBox(-1.5F, 10, -1, 3, 2, 2),
                PartPose.offset(4.5F, 0.1F, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(40, 0).addBox(-1, 0, -1, 2, 7, 2)
                .texOffs(12, 27).addBox(-1.5F, 5, -1.5F, 3, 2, 3)
                .texOffs(56, 13).addBox(-1, 7, -1, 2, 4, 2)
                .texOffs(18, 21).addBox(-1.5F, 10, -2, 3, 2, 4, new CubeDeformation(0.035F)),
                PartPose.offset(1.9F, 12, 0));
        return LayerDefinition.create(mesh, 64, 32).bakeRoot();
    }

    static ModelPart colossus() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(54, 0).addBox(-6, 1, -4, 12, 12, 8)
                .texOffs(0, 0).addBox(-8, -10, -5.5F, 16, 13, 11)
                .texOffs(72, 58).addBox(-6, -7, -6.5F, 12, 8, 2)
                .texOffs(58, 42).addBox(-5, -14, -4, 10, 6, 8),
                PartPose.offset(0, -4, 0));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(38, 24).addBox(-4.5F, -10, -4, 9, 10, 8)
                .texOffs(36, 58).addBox(-5, -11, -4, 10, 2, 8, new CubeDeformation(0.04F)),
                PartPose.offset(0, -11, -1));
        head.addOrReplaceChild("crown_shard", CubeListBuilder.create()
                .texOffs(100, 58).addBox(-1.5F, -4, -1.5F, 3, 5, 3, new CubeDeformation(0.04F)),
                PartPose.offsetAndRotation(2.7F, -10, 1.7F, 0.06981F, 0, 0.24435F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(94, 0).addBox(-3, -1, -3.5F, 6, 12, 7)
                .texOffs(0, 24).addBox(-4.5F, -5, -5, 9, 8, 10)
                .texOffs(72, 24).addBox(-3.5F, 9, -4, 7, 10, 8)
                .texOffs(94, 42).addBox(-4, 17, -4.5F, 8, 5, 9),
                PartPose.offset(-9, -7, 0));
        rightArm.addOrReplaceChild("right_crest", CubeListBuilder.create()
                .texOffs(102, 24).addBox(-2, -5, -2, 4, 7, 4, new CubeDeformation(0.04F)),
                PartPose.offsetAndRotation(-1.8F, -4, 1, -0.12217F, 0, -0.2618F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(30, 42).addBox(-3.5F, 0, -3.5F, 7, 9, 7)
                .texOffs(0, 42).addBox(-3.5F, 7, -4, 7, 8, 8, new CubeDeformation(0.04F))
                .texOffs(0, 58).addBox(-4, 13, -5, 8, 4, 10),
                PartPose.offset(-4.7F, 7, 0));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(94, 0).addBox(-3, -1, -3.5F, 6, 12, 7)
                .texOffs(0, 24).addBox(-4.5F, -5, -5, 9, 8, 10)
                .texOffs(72, 24).addBox(-3.5F, 9, -4, 7, 10, 8)
                .texOffs(94, 42).addBox(-4, 17, -4.5F, 8, 5, 9),
                PartPose.offset(9, -7, 0));
        leftArm.addOrReplaceChild("left_crest", CubeListBuilder.create()
                .texOffs(102, 24).addBox(-2, -5, -2, 4, 7, 4, new CubeDeformation(0.04F)),
                PartPose.offsetAndRotation(1.8F, -4, 1, 0.27925F, 0, 0.5236F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(30, 42).addBox(-3.5F, 0, -3.5F, 7, 9, 7)
                .texOffs(0, 42).addBox(-3.5F, 7, -4, 7, 8, 8, new CubeDeformation(0.04F))
                .texOffs(0, 58).addBox(-4, 13, -5, 8, 4, 10),
                PartPose.offset(4.7F, 7, 0));
        return LayerDefinition.create(mesh, 128, 128).bakeRoot();
    }

    static ModelPart fiend() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4, -5, -3.5F, 8, 9, 7)
                .texOffs(40, 27).addBox(-3, -4, -4.2F, 6, 7, 2)
                .texOffs(0, 27).addBox(-3, 3, -2, 6, 4, 5)
                .texOffs(22, 27).addBox(-2, -7, 1, 4, 4, 5, new CubeDeformation(0.08F)),
                PartPose.offset(0, 10.5F, 1));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 16).addBox(-3.5F, -5, -4, 7, 5, 6)
                .texOffs(32, 36).addBox(-2.5F, -1.5F, -5, 5, 2, 5, new CubeDeformation(0.03F)),
                PartPose.offsetAndRotation(0, -3.6F, -4.5F, -0.15708F, 0, 0));
        PartDefinition rightHorn = head.addOrReplaceChild("right_horn", CubeListBuilder.create()
                .texOffs(0, 36).addBox(-1.5F, -5, -1.5F, 3, 6, 3),
                PartPose.offsetAndRotation(-2.4F, -4.2F, 0.7F, -0.89012F, -0.13963F, -0.55851F));
        rightHorn.addOrReplaceChild("right_tine", CubeListBuilder.create()
                .texOffs(22, 45).addBox(-0.5F, -3, -0.5F, 1, 4, 1),
                PartPose.offsetAndRotation(0, -4.6F, 0.6F, -0.50615F, 0, 0));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(30, 0).addBox(-2, -1, -2.5F, 4, 8, 5)
                .texOffs(44, 16).addBox(-2.5F, -1.5F, -2.5F, 5, 4, 5, new CubeDeformation(0.08F)),
                PartPose.offsetAndRotation(-4.6F, -3.2F, 0, 0.15708F, 0, 0.2618F));
        rightArm.addOrReplaceChild("right_forearm", CubeListBuilder.create()
                .texOffs(26, 16).addBox(-2, 0, -2.5F, 4, 6, 5, new CubeDeformation(0.045F))
                .texOffs(12, 36).addBox(-2.5F, 4.5F, -3, 5, 3, 5)
                .texOffs(16, 45).addBox(-2.1F, 7, -3, 1, 3, 2)
                .texOffs(56, 27).addBox(-0.5F, 7, -3.5F, 1, 4, 2)
                .texOffs(16, 45).addBox(1, 7, -3, 1, 3, 2),
                PartPose.offsetAndRotation(0, 6, 0, -0.5236F, 0, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(48, 0).addBox(-1.5F, -1, -2, 3, 6, 4)
                .texOffs(52, 36).addBox(-1.5F, 4, -1, 3, 4, 3, new CubeDeformation(0.045F))
                .texOffs(0, 45).addBox(-1.5F, 7, -3, 3, 2, 5),
                PartPose.offset(-2.7F, 15, 2));
        PartDefinition leftHorn = head.addOrReplaceChild("left_horn", CubeListBuilder.create()
                .texOffs(0, 36).addBox(-1.5F, -5, -1.5F, 3, 6, 3),
                PartPose.offsetAndRotation(2.4F, -4.2F, 0.7F, -1.11701F, 0.19199F, 0.7854F));
        leftHorn.addOrReplaceChild("left_tine", CubeListBuilder.create()
                .texOffs(22, 45).addBox(-0.5F, -3, -0.5F, 1, 4, 1),
                PartPose.offsetAndRotation(0, -4.6F, 0.6F, -0.50615F, 0, 0));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(30, 0).addBox(-2, -1, -2.5F, 4, 8, 5)
                .texOffs(44, 16).addBox(-2.5F, -1.5F, -2.5F, 5, 4, 5, new CubeDeformation(0.08F)),
                PartPose.offsetAndRotation(4.6F, -3.2F, 0, 0.15708F, 0, -0.2618F));
        leftArm.addOrReplaceChild("left_forearm", CubeListBuilder.create()
                .texOffs(26, 16).addBox(-2, 0, -2.5F, 4, 6, 5, new CubeDeformation(0.045F))
                .texOffs(12, 36).addBox(-2.5F, 4.5F, -3, 5, 3, 5)
                .texOffs(16, 45).addBox(-2.1F, 7, -3, 1, 3, 2)
                .texOffs(56, 27).addBox(-0.5F, 7, -3.5F, 1, 4, 2)
                .texOffs(16, 45).addBox(1, 7, -3, 1, 3, 2),
                PartPose.offsetAndRotation(0, 6, 0, -0.5236F, 0, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(48, 0).addBox(-1.5F, -1, -2, 3, 6, 4)
                .texOffs(52, 36).addBox(-1.5F, 4, -1, 3, 4, 3, new CubeDeformation(0.045F))
                .texOffs(0, 45).addBox(-1.5F, 7, -3, 3, 2, 5),
                PartPose.offset(2.7F, 15, 2));
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    static ModelPart thrall() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4, -3, -3, 8, 9, 6)
                .texOffs(26, 23).addBox(-3.5F, -1, -3.5F, 7, 6, 1)
                .texOffs(28, 0).addBox(-4.5F, 5, -3.5F, 9, 2, 7),
                PartPose.offset(0, 12, 0));
        body.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 15).addBox(-3, -3, -2.5F, 6, 3, 5)
                .texOffs(0, 23).addBox(-3.5F, -3.5F, -3, 7, 1, 6),
                PartPose.offset(0, -2.2F, -0.4F));
        body.addOrReplaceChild("chimney", CubeListBuilder.create()
                .texOffs(40, 15).addBox(-1.5F, -4, -1.5F, 3, 5, 3)
                .texOffs(14, 30).addBox(-2, -5, -2, 4, 2, 4),
                PartPose.offsetAndRotation(1, -2, 1.2F, 0.15708F, 0, 0.12217F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(42, 23).addBox(-1.5F, -1, -2, 3, 3, 4)
                .texOffs(52, 15).addBox(-1, 2, -1.5F, 2, 4, 3)
                .texOffs(0, 30).addBox(-1.5F, 5, -2, 3, 3, 4),
                PartPose.offsetAndRotation(-4.7F, -1.8F, 0, 0, 0, 0.15708F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(40, 15).addBox(-1.5F, -1, -1.5F, 3, 5, 3)
                .texOffs(22, 15).addBox(-2, 3, -2.5F, 4, 3, 5),
                PartPose.offset(-2.6F, 18, 0));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(42, 23).addBox(-1.5F, -1, -2, 3, 3, 4)
                .texOffs(52, 15).addBox(-1, 2, -1.5F, 2, 4, 3)
                .texOffs(0, 30).addBox(-1.5F, 5, -2, 3, 3, 4),
                PartPose.offsetAndRotation(4.7F, -1.8F, 0, 0, 0, -0.15708F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(40, 15).addBox(-1.5F, -1, -1.5F, 3, 5, 3)
                .texOffs(22, 15).addBox(-2, 3, -2.5F, 4, 3, 5),
                PartPose.offset(2.6F, 18, 0));
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }
}
