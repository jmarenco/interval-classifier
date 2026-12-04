package frontend;

import branchandprice.PricingHeuristic;
import branchandprice.PricingHeuristicWithBranching;
import branchandprice.Solver;
import general.Instance;
import general.InstanceReader;
import general.RandomInstance;
import general.Solution;
import heuristic.Heuristic;
import heuristic.Heuristics;
import heuristic.RandomInitialCentroids;
import heuristic.SimpleRecalculate;
import model.RectangularModel;

public class EntryPoint
{
	private static String _version = "0.16";
	private static ArgMap _argmap;
	
	public static void main(String[] args)
	{
		_argmap = new ArgMap(args);
		
		if( _argmap.containsArg("-help") )
		{
			showParameters();
			return;
		}
		
		processParameters();

		Instance instance = getInstance();
		Solution solution = null;

		if( _argmap.stringArg("-m", "xxx").equals("model") )
		{
			RectangularModel model = new RectangularModel(instance);
			solution = model.run();
		}

		if( _argmap.stringArg("-m", "xxx").equals("kmeans") )
		{
			Heuristic heuristic = Heuristics.basic(instance);
			solution = heuristic.run();
		}

		if( _argmap.stringArg("-m", "xxx").equals("bap") )
		{
			Solver solver = new Solver(instance);
			solution = solver.solve();
		}
		
		if( _argmap.containsArg("-show"))
		{
			new Viewer(instance, "Instance");
			new Viewer(instance, solution, "Solution");
		}
		
		if( _argmap.containsArg("-printsolution") )
			solution.print();
	}
	
	private static void showParameters()
	{
		System.out.println("Interval Classifier v" + _version);
		System.out.println();
		System.out.println("-m [s]       Method [model|kmeans|bap]");
		System.out.println("-d [i]       Dimension");
		System.out.println("-n [i]       Number of points");
		System.out.println("-c [i]       Number of clusters in each class");
		System.out.println("-o [i]       Number of outliers");
		System.out.println("-disp [f]    Dispersion in each cluster");
		System.out.println("-seed [i]    Random seed for construction of instance");
		System.out.println("-file [s]    Read instance from file");
		System.out.println("-gfile [s]   Read instance from file with ground truth");
		System.out.println("-addo [i]    Add outliers to the instance");
		System.out.println("-maxtime [i] Time limit in seconds");
		System.out.println("-panic [i]   Panic time in seconds");
		System.out.println("-branch [s]  Branching strategy [rf|side]");
		System.out.println("-price [s]   Pricing strategy [model|heur]");
		System.out.println("-hrp  		 Heuristic pricing at root");
		System.out.println("-is          Initial singleton columns");
		System.out.println("-ik          Initial columns from k-means heuristic");
		System.out.println("-ds(r) [f]   Dual stabilization (only in root) with factor f");
		System.out.println("-nomh 		 Disable master heuristic");
		System.out.println("-phf [f]     Fraction of points to consider in pricing heuristics");
		System.out.println("-rounds [i]  Heuristic rounds");
		System.out.println("-hs [i]      Random seed for heuristic");
		System.out.println("-hf [s]      Factor for heuristic [exp|linear]");
		System.out.println("-hden [f]    Denominator for heuristic");
		System.out.println("-mrd [f]     Maximum relative distance for heuristic");
		System.out.println("-verbose     Show log");
		System.out.println("-show        Show solutions");
	}
	
	private static void processParameters()
	{
		Heuristic.setRounds(_argmap.intArg("-rounds", 10));
		Heuristic.setMaxTime(_argmap.intArg("-maxtime", 3600));
    	Heuristic.setShowSummary(_argmap.stringArg("-m", "xxx").equals("kmeans"));
    	
    	SimpleRecalculate.setFactor(_argmap.stringArg("-hf", "exp"));
    	SimpleRecalculate.setDenominator(_argmap.doubleArg("-hden", 10));
    	SimpleRecalculate.setMaxRelativeDistance(_argmap.doubleArg("-mrd", 1));
    	RandomInitialCentroids.setSeed(_argmap.intArg("-hs", 0));
    	
		RectangularModel.setMaxTime(_argmap.intArg("-maxtime", 3600));
		RectangularModel.setVerbose(_argmap.containsArg("-verbose"));
		
		Solver.setMaxTime(_argmap.intArg("-maxtime", 3600));
		Solver.setPanicTime(_argmap.intArg("-panic", 30));
		Solver.setInitialSingletons(_argmap.containsArg("-is"));
		Solver.setInitialkMeans(_argmap.containsArg("-ik"));
		Solver.setDualStabilizer(Math.max(_argmap.doubleArg("-ds", 0), _argmap.doubleArg("-dsr", 0)));
		Solver.onlyStabilizeRoot(_argmap.containsArg("-dsr"));
		Solver.setVerbose(_argmap.containsArg("-verbose"));
		Solver.setPricingLog(_argmap.containsArg("-pricinglog"));
		Solver.setBrancher(_argmap.stringArg("-branch", "rf").equals("rf") ? Solver.Brancher.RyanFoster : Solver.Brancher.Side);
		Solver.setPricer(_argmap.stringArg("-price", "model").equals("heur") ? Solver.Pricer.Heuristic : Solver.Pricer.Model);
		Solver.setRootPricer(_argmap.containsArg("-hrp"));
		Solver.setMasterHeuristic(_argmap.containsArg("-nomh") == false);
		
		PricingHeuristic.setFraction(_argmap.doubleArg("-phf", 0.05));
		PricingHeuristicWithBranching.setFraction(_argmap.doubleArg("-phf", 0.05));
	}

	private static Instance getInstance()
	{
		int dim = _argmap.intArg("-d", 2);
		int points = _argmap.intArg("-n", 50);
		int clusters = _argmap.intArg("-c", 3);
		int outliers = _argmap.intArg("-o", 0);
		double disp = _argmap.doubleArg("-disp", 0.5);
		int seed = _argmap.intArg("-seed", 5);
		
		Instance instance = null;
		
		if( _argmap.containsArg("-file") )
			instance = InstanceReader.constructFromFile(_argmap.stringArg("-file", "xxx"), clusters);
		else if( _argmap.containsArg("-gfile") )
			instance = InstanceReader.constructFromFileWithGroundTruth(_argmap.stringArg("-gfile", "xxx"));
		else
			instance = RandomInstance.generate(dim, points, clusters, disp, seed);
		
		instance.setOutliers(outliers);
		RandomInstance.addOutliers(instance, _argmap.intArg("-addo", 0), seed+2);

		// Override of number of clusters for instances coming from text files
		if( (_argmap.containsArg("-file") || _argmap.containsArg("-gfile")) && _argmap.containsArg("-c") )
		{
			for(int i=0; i<instance.getClasses(); ++i)
				instance.setClusters(i, clusters);
		}

		if( _argmap.containsArg("-printinstance") )
			instance.print();
		
		return instance;
	}
	
	public static String getVersion()
	{
		return _version;
	}
	
	public static ArgMap getArgs()
	{
		return _argmap;
	}
}
