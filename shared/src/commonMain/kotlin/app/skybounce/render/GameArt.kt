package app.skybounce.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import app.skybounce.core.BedType
import app.skybounce.core.DashPlace
import app.skybounce.core.PickupKind
import org.jetbrains.compose.resources.imageResource
import skybounce.shared.generated.resources.Res
import skybounce.shared.generated.resources.*

/**
 * All bitmap art. Files live in shared/src/commonMain/composeResources/drawable and are produced by
 * `node art/build.mjs` from the raw sheets in art/raw (see art/README.md). Every sprite is cut so
 * that its anchor is the centre of the image:
 *  - poses: the character's body centre (the 13-unit collision circle),
 *  - beds: the centre of the jumping mat's surface line,
 *  - pickups and clouds: the visual centre.
 */
class GameArt(
    /** One set per world (index = world): Earth, Space, the Moon, Mars, Jupiter (files named "storm"), Europa ("frost"). */
    val beds: List<Map<BedType, ImageBitmap>>,
    /** A crumbling trampoline in pieces, per world: drawn as it falls away after its one bounce. */
    val brokenBeds: List<ImageBitmap>,
    val pickups: Map<PickupKind, ImageBitmap>,
    val clouds: List<ImageBitmap>,
    /** The open air of each sky by zone id, very small: what is seen for the moment before the sky itself is in (see SkyShelf). */
    val airs: List<ImageBitmap>,
    /** Clouds that take their light live (see [Light]): five heaped ones and two thin ones that drift, and four broad heaps for floors of cloud. */
    val vapour: List<ImageBitmap>,
    val heaps: List<ImageBitmap>,
    /** The stars she collects, turning: 24 steps of half a turn, 6 to a row. */
    val starTurn: ImageBitmap,
    val bigStarTurn: ImageBitmap,
    /** The separate body pieces of the jointed character (see Rig.kt). */
    val parts: RigParts,
    /** Her, as she is in the game: her colours, her form and what the shop can dye (see Figure.kt). */
    val her: HerArt,
    val star: ImageBitmap,
    val bigStar: ImageBitmap,
    val rankIcon: ImageBitmap,
    val journalIcon: ImageBitmap,
    /** World-select globes (index = world) and journal keepsakes (index = zone id). */
    val planets: List<ImageBitmap>,
    val keepsakes: List<ImageBitmap>,
    /** A post of the gate into each world. */
    val gatePosts: List<ImageBitmap>,
    /** Hot air balloons of the balloon fields; the envelope is the same circle in each (see art/build.mjs). */
    val hotAir: List<ImageBitmap>,
    /** The hoop of the hoop runs: the middle of its ring is the middle of the image (see art/build.mjs). */
    val hoop: ImageBitmap,
    /** The tutorial's gesture hints: a hand with its thumb out (it presses, slides and flicks), and a phone held in a hand (it tilts). */
    val thumb: ImageBitmap,
    val tiltPhone: ImageBitmap,
    /** Background life, in the order of Sights.all (see Sights.kt and art/build.mjs). */
    val sights: List<ImageBitmap>,
    /** The floating ground that some of them stand on: ice, and red rock (see [GROUNDS]). */
    val isles: List<ImageBitmap>,
    /**
     * The flying sights, each as three pictures: the body, and a wing lying flat, its upper side and its
     * underside (swallow, goose, hawk). The game bends and beats the wings itself (see WingBeat.kt).
     */
    val birds: List<List<ImageBitmap>>,
    /** The round bodies of the slingshot runs, one per world and a golden spare. */
    val slings: List<ImageBitmap>,
    /** Falling rocks with a trampoline on top: the middle of the image is the mat's surface line. */
    val meteors: List<ImageBitmap>,
    /** Hailstones: two for each world, in the order of the worlds. */
    val hail: List<ImageBitmap>,
    /** Wisps of mist, each a short low curve: what the rising air of a thermal holds over her while it hails. */
    val mist: List<ImageBitmap>,
    /** The ice her boost and dash freeze under while a hailstone has her stunned: a sheet with no edge, to be cut to a button's shape. */
    val ice: ImageBitmap,
    /** A gale's sail: full of wind, slack, with her weight on it, and torn. She lands on the middle of each picture, and the wind blows to the right. */
    val sails: List<ImageBitmap>,
    /** The stripe of each of those alone, in grey, to be drawn over it in another colour. */
    val sailStripes: List<ImageBitmap>,
    /** A gale's gust, blowing to the right: the cloud at its front, and the streamers behind it. */
    val galeFront: ImageBitmap,
    val galeStreams: List<ImageBitmap>,
    /** The fiend of the chase: the painted parts of his jointed rig. */
    val keeper: KeeperParts,
    /** The spring launcher of the launcher puzzle, made of cloud, in pieces: the cushion she lands on, its coil, and the mound it stands on. */
    val launcher: List<ImageBitmap>,
    /** The lightning of a charged bounce: painted electric arcs, each bending round the middle of its picture. */
    val chargeArcs: List<ImageBitmap>,
    /** The seesaw puzzle: its plank (lying level, cushions at both ends) and its rock. */
    val seesaw: List<ImageBitmap>,
    /** The comic scenes of the Dash's result card (see DashOops.kt). */
    val oops: OopsArt,
    /** Small solid things: see Solids.kt. */
    val bits: BitsArt,
    val hoops: HoopArt,
    val air: AirArt,
) {
    /** Every bitmap, for [ready]. */
    val all: List<ImageBitmap> by lazy {
        beds.flatMap { it.values } + brokenBeds + pickups.values + clouds + airs + vapour + heaps + starTurn + bigStarTurn + parts.all + her.all +
            gatePosts + listOf(star, bigStar, rankIcon, journalIcon, thumb, tiltPhone) + planets + keepsakes + hotAir + hoop + sights + isles + slings + meteors + hail + mist + ice + sails + sailStripes + galeFront + galeStreams + keeper.all + chargeArcs + seesaw + launcher + oops.all + birds.flatten() + bits.all + hoops.all + air.all
    }

    /** What any run can show, whichever world it is in: the pictures sent to the graphics card ahead of play (see `Textures`). */
    val run: List<ImageBitmap> by lazy {
        parts.all + her.all + bits.all + hoops.all + air.all + gatePosts + listOf(star, starTurn, bigStarTurn, hoop) + pickups.values + vapour + heaps + hotAir + meteors + hail + mist + ice + sails + sailStripes + galeFront + galeStreams + slings + seesaw + launcher + chargeArcs + keeper.all + birds.flatten() + oops.all + clouds
    }

    /**
     * True once every picture has been decoded. On the web a picture is an empty 1x1 bitmap until
     * its file has arrived; everywhere else pictures load at once and this is true from the start.
     */
    val ready: Boolean by lazy { all.all { it.width > 1 } }
}

/**
 * The Keeper's body in pieces, for his jointed rig (KeeperRig.kt; cut by art/build.mjs from `keeper_parts`,
 * `keeper_faces` and `keeper_front`). [faces] are his whole head in its helmet with each face, all on one canvas:
 * scowling, shouting, gleeful, dazed. Both arms are the same two pieces, and both legs the same three.
 */
class KeeperParts(
    val faces: List<ImageBitmap>, val torso: ImageBitmap, val upperArm: ImageBitmap,
    val forearm: ImageBitmap, val thigh: ImageBitmap, val shin: ImageBitmap, val boot: ImageBitmap,
    /** His net in three pieces: the frame (handle and hoop), its bag hanging limp, and the bag full. */
    val hoop: ImageBitmap, val bag: ImageBitmap, val sack: ImageBitmap,
    /** His head and torso from straight in front, for the middle of a turn. */
    val headFront: ImageBitmap, val torsoFront: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = faces + listOf(headFront, torsoFront, torso, upperArm, forearm, thigh, shin, boot, hoop, bag, sack)
}

class RigParts(
    /**
     * Her head with each face, indexed by [app.skybounce.game.Expression]. The first is her everyday
     * head; the rest are the reaction faces, which share a canvas and pivot of their own (see RigShape).
     */
    val heads: List<ImageBitmap>, val torso: ImageBitmap, val upperArm: ImageBitmap,
    val forearm: ImageBitmap, val hand: ImageBitmap, val thigh: ImageBitmap, val shin: ImageBitmap, val foot: ImageBitmap,
    /** Grey masks, the same size as the piece they cover, drawn tinted over it to change its colour. */
    val torsoScarf: ImageBitmap, val torsoJacket: ImageBitmap, val upperArmJacket: ImageBitmap, val forearmJacket: ImageBitmap,
    /** Her head and torso from straight in front, for the middle of a turn, and the torso's masks. */
    val headFront: ImageBitmap, val torsoFront: ImageBitmap, val torsoFrontScarf: ImageBitmap, val torsoFrontJacket: ImageBitmap,
    /** The inside of her jacket where it falls open in front, from the side and from the front: behind her legs. */
    val torsoInside: ImageBitmap, val torsoFrontInside: ImageBitmap,
) {
    val all: List<ImageBitmap> get() = heads + listOf(torso, upperArm, forearm, hand, thigh, shin, foot, torsoScarf, torsoJacket, upperArmJacket, forearmJacket,
        headFront, torsoFront, torsoFrontScarf, torsoFrontJacket, torsoInside, torsoFrontInside)
}

@Composable
fun rememberGameArt(): GameArt {
    val beds = listOf(
        mapOf(
            BedType.Normal to imageResource(Res.drawable.bed_normal), BedType.Power to imageResource(Res.drawable.bed_power),
            BedType.Drift to imageResource(Res.drawable.bed_drift), BedType.Rotate to imageResource(Res.drawable.bed_rotate),
            BedType.Crumble to imageResource(Res.drawable.bed_crumble), BedType.Blink to imageResource(Res.drawable.bed_blink),
            BedType.Bumper to imageResource(Res.drawable.bed_bumper),
        ),
        mapOf(
            BedType.Normal to imageResource(Res.drawable.bed_space_normal), BedType.Power to imageResource(Res.drawable.bed_space_power),
            BedType.Drift to imageResource(Res.drawable.bed_space_drift), BedType.Rotate to imageResource(Res.drawable.bed_space_rotate),
            BedType.Crumble to imageResource(Res.drawable.bed_space_crumble), BedType.Blink to imageResource(Res.drawable.bed_space_blink),
            BedType.Bumper to imageResource(Res.drawable.bed_space_bumper),
        ),
        mapOf(
            BedType.Normal to imageResource(Res.drawable.bed_luna_normal), BedType.Power to imageResource(Res.drawable.bed_luna_power),
            BedType.Drift to imageResource(Res.drawable.bed_luna_drift), BedType.Rotate to imageResource(Res.drawable.bed_luna_rotate),
            BedType.Crumble to imageResource(Res.drawable.bed_luna_crumble), BedType.Blink to imageResource(Res.drawable.bed_luna_blink),
            BedType.Bumper to imageResource(Res.drawable.bed_luna_bumper),
        ),
        mapOf(
            BedType.Normal to imageResource(Res.drawable.bed_mars_normal), BedType.Power to imageResource(Res.drawable.bed_mars_power),
            BedType.Drift to imageResource(Res.drawable.bed_mars_drift), BedType.Rotate to imageResource(Res.drawable.bed_mars_rotate),
            BedType.Crumble to imageResource(Res.drawable.bed_mars_crumble), BedType.Blink to imageResource(Res.drawable.bed_mars_blink),
            BedType.Bumper to imageResource(Res.drawable.bed_mars_bumper),
        ),
        mapOf(
            BedType.Normal to imageResource(Res.drawable.bed_storm_normal), BedType.Power to imageResource(Res.drawable.bed_storm_power),
            BedType.Drift to imageResource(Res.drawable.bed_storm_drift), BedType.Rotate to imageResource(Res.drawable.bed_storm_rotate),
            BedType.Crumble to imageResource(Res.drawable.bed_storm_crumble), BedType.Blink to imageResource(Res.drawable.bed_storm_blink),
            BedType.Bumper to imageResource(Res.drawable.bed_storm_bumper),
        ),
        mapOf(
            BedType.Normal to imageResource(Res.drawable.bed_frost_normal), BedType.Power to imageResource(Res.drawable.bed_frost_power),
            BedType.Drift to imageResource(Res.drawable.bed_frost_drift), BedType.Rotate to imageResource(Res.drawable.bed_frost_rotate),
            BedType.Crumble to imageResource(Res.drawable.bed_frost_crumble), BedType.Blink to imageResource(Res.drawable.bed_frost_blink),
            BedType.Bumper to imageResource(Res.drawable.bed_frost_bumper),
        ),
    )
    val brokenBeds = listOf(
        imageResource(Res.drawable.bed_crumble_broken), imageResource(Res.drawable.bed_space_crumble_broken), imageResource(Res.drawable.bed_luna_crumble_broken),
        imageResource(Res.drawable.bed_mars_crumble_broken), imageResource(Res.drawable.bed_storm_crumble_broken), imageResource(Res.drawable.bed_frost_crumble_broken),
    )
    val pickups = mapOf(
        PickupKind.Spring to imageResource(Res.drawable.pickup_spring),
        PickupKind.Dash to imageResource(Res.drawable.pickup_dash),
        PickupKind.Bubble to imageResource(Res.drawable.pickup_bubble),
        PickupKind.Balloon to imageResource(Res.drawable.pickup_balloon),
    )
    val clouds = listOf(
        imageResource(Res.drawable.cloud_1), imageResource(Res.drawable.cloud_2), imageResource(Res.drawable.cloud_3),
        imageResource(Res.drawable.cloud_4), imageResource(Res.drawable.cloud_5), imageResource(Res.drawable.cloud_6),
    )
    val vapour = listOf(
        imageResource(Res.drawable.vapour_tower), imageResource(Res.drawable.vapour_broad), imageResource(Res.drawable.vapour_plump), imageResource(Res.drawable.vapour_low),
        imageResource(Res.drawable.vapour_wave), imageResource(Res.drawable.vapour_streak_a), imageResource(Res.drawable.vapour_streak_b),
    )
    val heaps = listOf(
        imageResource(Res.drawable.vapour_heap_a), imageResource(Res.drawable.vapour_heap_b), imageResource(Res.drawable.vapour_heap_c), imageResource(Res.drawable.vapour_heap_d),
    )
    val starTurn = imageResource(Res.drawable.star_turn)
    val bigStarTurn = imageResource(Res.drawable.bigstar_turn)
    val airs = listOf(
        imageResource(Res.drawable.still_lowlands), imageResource(Res.drawable.still_canopy),
        imageResource(Res.drawable.still_gardens), imageResource(Res.drawable.still_wildblue),
        imageResource(Res.drawable.still_aurora), imageResource(Res.drawable.still_orbit), imageResource(Res.drawable.still_moon), imageResource(Res.drawable.still_cosmos),
        imageResource(Res.drawable.still_luna1), imageResource(Res.drawable.still_luna2), imageResource(Res.drawable.still_luna3),
        imageResource(Res.drawable.still_mars1), imageResource(Res.drawable.still_mars2), imageResource(Res.drawable.still_mars3),
        imageResource(Res.drawable.still_storm1), imageResource(Res.drawable.still_storm2), imageResource(Res.drawable.still_storm3),
        imageResource(Res.drawable.still_frost1), imageResource(Res.drawable.still_frost2), imageResource(Res.drawable.still_frost3),
    )
    val parts = RigParts(
        listOf(
            imageResource(Res.drawable.part_head), imageResource(Res.drawable.part_head_joy), imageResource(Res.drawable.part_head_worried),
            imageResource(Res.drawable.part_head_grit),
        ),
        imageResource(Res.drawable.part_torso), imageResource(Res.drawable.part_upperarm),
        imageResource(Res.drawable.part_forearm), imageResource(Res.drawable.part_hand),
        imageResource(Res.drawable.part_thigh), imageResource(Res.drawable.part_shin), imageResource(Res.drawable.part_foot),
        imageResource(Res.drawable.part_torso_scarf), imageResource(Res.drawable.part_torso_jacket),
        imageResource(Res.drawable.part_upperarm_jacket), imageResource(Res.drawable.part_forearm_jacket),
        imageResource(Res.drawable.part_head_front), imageResource(Res.drawable.part_torso_front),
        imageResource(Res.drawable.part_torso_front_scarf), imageResource(Res.drawable.part_torso_front_jacket),
        imageResource(Res.drawable.part_torso_inside), imageResource(Res.drawable.part_torso_front_inside),
    )
    val her = HerArt(imageResource(Res.drawable.her), imageResource(Res.drawable.her_form), imageResource(Res.drawable.her_dye))
    val star = imageResource(Res.drawable.icon_star)
    val bigStar = imageResource(Res.drawable.icon_bigstar)
    val rankIcon = imageResource(Res.drawable.icon_rank)
    val journalIcon = imageResource(Res.drawable.icon_journal)
    val planets = listOf(
        imageResource(Res.drawable.planet_earth), imageResource(Res.drawable.planet_space), imageResource(Res.drawable.planet_moon), imageResource(Res.drawable.planet_mars),
        imageResource(Res.drawable.planet_storm), imageResource(Res.drawable.planet_frost),
    )
    val keepsakes = listOf(
        imageResource(Res.drawable.keepsake_0), imageResource(Res.drawable.keepsake_1), imageResource(Res.drawable.keepsake_2), imageResource(Res.drawable.keepsake_3),
        imageResource(Res.drawable.keepsake_4), imageResource(Res.drawable.keepsake_orbit), imageResource(Res.drawable.keepsake_5), imageResource(Res.drawable.keepsake_6), imageResource(Res.drawable.keepsake_7),
        imageResource(Res.drawable.keepsake_8), imageResource(Res.drawable.keepsake_9), imageResource(Res.drawable.keepsake_10), imageResource(Res.drawable.keepsake_11),
        imageResource(Res.drawable.keepsake_12), imageResource(Res.drawable.keepsake_13), imageResource(Res.drawable.keepsake_14), imageResource(Res.drawable.keepsake_15),
        imageResource(Res.drawable.keepsake_16), imageResource(Res.drawable.keepsake_17), imageResource(Res.drawable.keepsake_18),
    )
    val gatePosts = listOf(
        imageResource(Res.drawable.gate_post_0), imageResource(Res.drawable.gate_post_space), imageResource(Res.drawable.gate_post_1), imageResource(Res.drawable.gate_post_2), imageResource(Res.drawable.gate_post_3), imageResource(Res.drawable.gate_post_4),
    )
    val hotAir = listOf(
        imageResource(Res.drawable.hotair_1), imageResource(Res.drawable.hotair_2),
        imageResource(Res.drawable.hotair_3), imageResource(Res.drawable.hotair_4),
    )
    val hoop = imageResource(Res.drawable.hoop)
    val thumb = imageResource(Res.drawable.icon_thumb)
    val tiltPhone = imageResource(Res.drawable.icon_tilt)
    val isles = listOf(imageResource(Res.drawable.isle_ice), imageResource(Res.drawable.isle_rock))
    val sights = listOf(
        imageResource(Res.drawable.sight_0), imageResource(Res.drawable.sight_1), imageResource(Res.drawable.sight_2), imageResource(Res.drawable.sight_3),
        imageResource(Res.drawable.sight_4), imageResource(Res.drawable.sight_5), imageResource(Res.drawable.sight_6), imageResource(Res.drawable.sight_7),
        imageResource(Res.drawable.sight_8), imageResource(Res.drawable.sight_9), imageResource(Res.drawable.sight_10), imageResource(Res.drawable.sight_11),
        imageResource(Res.drawable.sight_12), imageResource(Res.drawable.sight_13), imageResource(Res.drawable.sight_14), imageResource(Res.drawable.sight_15),
        imageResource(Res.drawable.sight_16), imageResource(Res.drawable.sight_17), imageResource(Res.drawable.sight_18), imageResource(Res.drawable.sight_19),
        imageResource(Res.drawable.sight_20), imageResource(Res.drawable.sight_21), imageResource(Res.drawable.sight_22), imageResource(Res.drawable.sight_23),
        imageResource(Res.drawable.sight_24), imageResource(Res.drawable.sight_25), imageResource(Res.drawable.sight_26), imageResource(Res.drawable.sight_27),
        imageResource(Res.drawable.sight_28), imageResource(Res.drawable.sight_29), imageResource(Res.drawable.sight_30), imageResource(Res.drawable.sight_31),
    )
    val birds = listOf(
        listOf(imageResource(Res.drawable.fly_swallow_body), imageResource(Res.drawable.fly_swallow_over), imageResource(Res.drawable.fly_swallow_under)),
        listOf(imageResource(Res.drawable.fly_goose_body), imageResource(Res.drawable.fly_goose_over), imageResource(Res.drawable.fly_goose_under)),
        listOf(imageResource(Res.drawable.fly_hawk_body), imageResource(Res.drawable.fly_hawk_over), imageResource(Res.drawable.fly_hawk_under)),
    )
    val slings = listOf(
        imageResource(Res.drawable.sling_0), imageResource(Res.drawable.sling_1), imageResource(Res.drawable.sling_2),
        imageResource(Res.drawable.sling_3), imageResource(Res.drawable.sling_4), imageResource(Res.drawable.sling_5),
    )
    val hail = listOf(
        imageResource(Res.drawable.hail_0), imageResource(Res.drawable.hail_1), imageResource(Res.drawable.hail_0), imageResource(Res.drawable.hail_1), // (the same ice falls in Space as on Earth)
        imageResource(Res.drawable.hail_2), imageResource(Res.drawable.hail_3), imageResource(Res.drawable.hail_4),
        imageResource(Res.drawable.hail_5), imageResource(Res.drawable.hail_6), imageResource(Res.drawable.hail_7), imageResource(Res.drawable.hail_8), imageResource(Res.drawable.hail_9),
    )
    val mist = listOf(imageResource(Res.drawable.hail_mist_0), imageResource(Res.drawable.hail_mist_1), imageResource(Res.drawable.hail_mist_2))
    val ice = imageResource(Res.drawable.hail_ice)
    val meteors = listOf(
        imageResource(Res.drawable.meteor_0), imageResource(Res.drawable.meteor_1), imageResource(Res.drawable.meteor_2), imageResource(Res.drawable.meteor_3),
    )
    val sails = listOf(imageResource(Res.drawable.sail_full), imageResource(Res.drawable.sail_slack), imageResource(Res.drawable.sail_struck), imageResource(Res.drawable.sail_torn))
    val sailStripes = listOf(imageResource(Res.drawable.sail_full_stripe), imageResource(Res.drawable.sail_slack_stripe), imageResource(Res.drawable.sail_struck_stripe), imageResource(Res.drawable.sail_torn_stripe))
    val galeFront = imageResource(Res.drawable.gale_front)
    val galeStreams = listOf(
        imageResource(Res.drawable.gale_stream_0), imageResource(Res.drawable.gale_stream_1), imageResource(Res.drawable.gale_stream_2), imageResource(Res.drawable.gale_stream_3),
    )
    val keeper = KeeperParts(
        listOf(imageResource(Res.drawable.keeper_face_0), imageResource(Res.drawable.keeper_face_1), imageResource(Res.drawable.keeper_face_2), imageResource(Res.drawable.keeper_face_3)),
        imageResource(Res.drawable.keeper_torso), imageResource(Res.drawable.keeper_upperarm),
        imageResource(Res.drawable.keeper_forearm), imageResource(Res.drawable.keeper_thigh), imageResource(Res.drawable.keeper_shin), imageResource(Res.drawable.keeper_boot),
        imageResource(Res.drawable.keeper_hoop), imageResource(Res.drawable.keeper_bag), imageResource(Res.drawable.keeper_sack),
        imageResource(Res.drawable.keeper_head_front), imageResource(Res.drawable.keeper_torso_front),
    )
    val launcher = listOf(imageResource(Res.drawable.launcher_plate), imageResource(Res.drawable.launcher_spring), imageResource(Res.drawable.launcher_base))
    val seesaw = listOf(imageResource(Res.drawable.seesaw_plank), imageResource(Res.drawable.seesaw_rock))
    val chargeArcs = listOf(
        imageResource(Res.drawable.charge_arc_0), imageResource(Res.drawable.charge_arc_1), imageResource(Res.drawable.charge_arc_2), imageResource(Res.drawable.charge_arc_3),
        imageResource(Res.drawable.charge_arc_4), imageResource(Res.drawable.charge_arc_5), imageResource(Res.drawable.charge_arc_6), imageResource(Res.drawable.charge_arc_7),
    )
    val oops = OopsArt(
        mapOf(
            DashPlace.Meteors to OopsPose(imageResource(Res.drawable.oops_bored), imageResource(Res.drawable.oops_bored_scarf), imageResource(Res.drawable.oops_bored_jacket)),
            DashPlace.Hail to OopsPose(imageResource(Res.drawable.oops_frozen), imageResource(Res.drawable.oops_frozen_scarf), null),
            DashPlace.Keeper to OopsPose(imageResource(Res.drawable.oops_sulk), imageResource(Res.drawable.oops_sulk_scarf), imageResource(Res.drawable.oops_sulk_jacket)),
            DashPlace.Trampolines to OopsPose(imageResource(Res.drawable.oops_worn), imageResource(Res.drawable.oops_worn_scarf), imageResource(Res.drawable.oops_worn_jacket)),
        ),
        keeper = imageResource(Res.drawable.oops_keeper), popped = imageResource(Res.drawable.oops_popped),
        heads = listOf(
            imageResource(Res.drawable.oops_head_yell), imageResource(Res.drawable.oops_head_strain), imageResource(Res.drawable.oops_head_dazed),
            imageResource(Res.drawable.oops_head_uhoh), imageResource(Res.drawable.oops_head_wince), imageResource(Res.drawable.oops_head_fedup),
        ),
        // (how tall each is follows from its wrist, which is as thick as the end of her forearm; art/build.mjs prints it and the joint)
        hands = listOf(
            Piece(imageResource(Res.drawable.oops_fist), 5.4f, 0.568f, 0.195f), Piece(imageResource(Res.drawable.oops_splayed), 6.9f, 0.494f, 0.153f),
            Piece(imageResource(Res.drawable.oops_flat), 5.1f, 0.139f, 0.209f),
        ),
        blink = imageResource(Res.drawable.oops_blink), parasol = imageResource(Res.drawable.oops_parasol), limp = imageResource(Res.drawable.oops_limp),
    )
    // imageResource returns the same bitmap once loaded, so the art is built once and then reused
    val bits = BitsArt(
        imageResource(Res.drawable.bits_balloon), imageResource(Res.drawable.bits_scrap), imageResource(Res.drawable.bits_paper),
        imageResource(Res.drawable.bits_seed), imageResource(Res.drawable.bits_ice), imageResource(Res.drawable.bits_dust),
    )
    val hoops = HoopArt(
        listOf(
            imageResource(Res.drawable.hoop_ring_0), imageResource(Res.drawable.hoop_ring_1), imageResource(Res.drawable.hoop_ring_2), imageResource(Res.drawable.hoop_ring_3), imageResource(Res.drawable.hoop_ring_4), imageResource(Res.drawable.hoop_ring_5),
        ),
        imageResource(Res.drawable.hoop_flags), imageResource(Res.drawable.hoop_lamps),
    )
    val air = AirArt(
        imageResource(Res.drawable.air_puffs), imageResource(Res.drawable.air_ring),
        imageResource(Res.drawable.air_launcher_base), imageResource(Res.drawable.air_launcher_plate), imageResource(Res.drawable.air_launcher_spring), imageResource(Res.drawable.air_launcher_gold),
        imageResource(Res.drawable.air_seesaw_wood), imageResource(Res.drawable.air_seesaw_cushions), imageResource(Res.drawable.air_seesaw_rock),
        listOf(imageResource(Res.drawable.fire_tail_a), imageResource(Res.drawable.fire_tail_b)), imageResource(Res.drawable.fire_jet),
    )
    return remember(beds, brokenBeds, pickups, clouds, airs, vapour, heaps, starTurn, bigStarTurn, parts.all, her.all, star, bigStar, rankIcon, journalIcon, planets, keepsakes, gatePosts, hotAir, hoop, thumb, tiltPhone, sights, isles, birds[0], birds[1], birds[2], slings, meteors, hail, mist, ice, sails, sailStripes, galeFront, galeStreams, keeper.all, launcher, chargeArcs, seesaw, oops.all, bits.all, hoops.all, air.all) {
        GameArt(beds, brokenBeds, pickups, clouds, airs, vapour, heaps, starTurn, bigStarTurn, parts, her, star, bigStar, rankIcon, journalIcon, planets, keepsakes, gatePosts, hotAir, hoop, thumb, tiltPhone, sights, isles, birds, slings, meteors, hail, mist, ice, sails, sailStripes, galeFront, galeStreams, keeper, launcher, chargeArcs, seesaw, oops, bits, hoops, air)
    }
}
